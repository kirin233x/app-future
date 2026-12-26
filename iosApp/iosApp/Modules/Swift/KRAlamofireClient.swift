import Alamofire
import Foundation

/// KRHttpModule 的网络实现（Alamofire）。ObjC 的 KRHttpModule 负责参数 / 回调，这里只管请求。
/// 事件以 JSON 字符串回传：progress / complete / error（协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt））。
@objcMembers
final class KRAlamofireClient: NSObject {
    static let shared = KRAlamofireClient()

    private let trust = KRHostTrustManager()

    /// 全局 Session；gzip 由系统自动解压，证书按域名校验（KRServerTrust）
    private lazy var session: Session = {
        let config = URLSessionConfiguration.af.default
        config.timeoutIntervalForRequest = 30
        return Session(configuration: config, serverTrustManager: trust)
    }()

    private static let tlsErrors: Set<URLError.Code> = [
        .serverCertificateUntrusted, .serverCertificateHasBadDate, .serverCertificateHasUnknownRoot, .serverCertificateNotYetValid, .secureConnectionFailed,
    ]

    private var requests: [String: Request] = [:]
    private let lock = NSLock()

    func request(_ id: String, params: [String: Any], onEvent: @escaping (String) -> Void) {
        let urlString = params["url"] as? String ?? ""
        let method = HTTPMethod(rawValue: (params["method"] as? String ?? "GET").uppercased())
        let timeout = (params["timeout"] as? NSNumber)?.doubleValue ?? 30
        let wantProgress = (params["progress"] as? NSNumber)?.boolValue ?? false
        var headers = HTTPHeaders()
        (params["headers"] as? [String: Any])?.forEach { headers.add(name: $0.key, value: "\($0.value)") }

        func emit(_ dict: [String: Any]) {
            guard let data = try? JSONSerialization.data(withJSONObject: dict), let text = String(data: data, encoding: .utf8) else { return }
            DispatchQueue.main.async { onEvent(text) }
        }
        func progress(_ p: Progress) {
            if wantProgress { emit(["event": "progress", "bytes": p.completedUnitCount, "total": p.totalUnitCount]) }
        }
        func fail(_ error: AFError?, _ fallback: String) {
            let code: String
            if error?.isExplicitlyCancelledError == true { code = "cancelled" }
            else if error?.isServerTrustEvaluationError == true || (error?.underlyingError as? URLError).map({ KRAlamofireClient.tlsErrors.contains($0.code) }) == true { code = "tls" }
            else if (error?.underlyingError as? URLError)?.code == .timedOut { code = "timeout" }
            else { code = "network" }
            emit(["event": "error", "code": code, "message": error?.localizedDescription ?? fallback])
        }
        func headerDict(_ r: HTTPURLResponse?) -> [String: String] {
            var out: [String: String] = [:]
            r?.allHeaderFields.forEach { out["\($0.key)"] = "\($0.value)" }
            return out
        }
        guard let url = URL(string: urlString) else {
            emit(["event": "error", "code": "invalid", "message": "URL 无效：\(urlString)"])
            return
        }
        if let tls = params["tls"] as? [String: Any], let host = url.host {
            trust.update(host: host, certificates: tls["certificates"] as? [String] ?? [], pins: tls["pins"] as? [String] ?? [])
        }
        let modifier: Session.RequestModifier = { $0.timeoutInterval = timeout }

        let req: Request
        if let parts = params["multipart"] as? [[String: Any]] {
            // 上传：multipart/form-data，文件由 Alamofire 流式读取
            req = session.upload(multipartFormData: { form in
                for p in parts {
                    let name = p["name"] as? String ?? "file"
                    if let path = p["filePath"] as? String {
                        let fileURL = URL(fileURLWithPath: path)
                        form.append(fileURL, withName: name,
                                    fileName: p["fileName"] as? String ?? fileURL.lastPathComponent,
                                    mimeType: p["contentType"] as? String ?? "application/octet-stream")
                    } else {
                        form.append(Data((p["value"] as? String ?? "").utf8), withName: name)
                    }
                }
            }, to: url, method: method, headers: headers, requestModifier: modifier)
            .uploadProgress { progress($0) }
            .responseData { resp in
                self.remove(id)
                if let r = resp.response {
                    emit(["event": "complete", "status": r.statusCode, "headers": headerDict(r), "bodyBase64": (resp.data ?? Data()).base64EncodedString()])
                } else { fail(resp.error, "上传失败") }
            }
        } else if let savePath = params["downloadTo"] as? String, !savePath.isEmpty {
            // 下载：直接写到目标文件
            let dest: DownloadRequest.Destination = { _, _ in
                (URL(fileURLWithPath: savePath), [.removePreviousFile, .createIntermediateDirectories])
            }
            req = session.download(url, method: method, headers: headers, requestModifier: modifier, to: dest)
                .downloadProgress { progress($0) }
                .response { resp in
                    self.remove(id)
                    if let r = resp.response, resp.error == nil {
                        emit(["event": "complete", "status": r.statusCode, "headers": headerDict(r), "bodyBase64": "", "savedPath": savePath])
                    } else { fail(resp.error, "下载失败") }
                }
        } else {
            var urlRequest = URLRequest(url: url)
            urlRequest.method = method
            urlRequest.headers = headers
            urlRequest.timeoutInterval = timeout
            if let b64 = params["bodyBase64"] as? String, let body = Data(base64Encoded: b64) {
                urlRequest.httpBody = body
            }
            req = session.request(urlRequest).responseData(emptyResponseCodes: Set(100...599)) { resp in
                self.remove(id)
                if let r = resp.response {
                    emit(["event": "complete", "status": r.statusCode, "headers": headerDict(r), "bodyBase64": (resp.data ?? Data()).base64EncodedString()])
                } else { fail(resp.error, "请求失败") }
            }
        }
        lock.lock(); requests[id] = req; lock.unlock()
    }

    func cancel(_ id: String) {
        lock.lock(); let r = requests.removeValue(forKey: id); lock.unlock()
        r?.cancel()
    }

    private func remove(_ id: String) {
        lock.lock(); requests.removeValue(forKey: id); lock.unlock()
    }
}
