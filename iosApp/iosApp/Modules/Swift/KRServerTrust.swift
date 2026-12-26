import Alamofire
import CryptoKit
import Foundation
import Security

/// 按域名选择证书校验方式：没有配置的域名返回 nil，走系统默认校验
final class KRHostTrustManager: ServerTrustManager {
    private var rules: [String: ServerTrustEvaluating] = [:]
    private let lock = NSLock()

    init() {
        super.init(allHostsMustBeEvaluated: false, evaluators: [:])
    }

    /// 每次请求前按共享层给的配置更新（没变就不重建）；nil = 恢复系统默认校验
    func update(host: String, tls: [String: Any]?) {
        lock.lock(); defer { lock.unlock() }
        let key = host.lowercased()
        guard let tls = tls else {
            rules[key] = nil
            return
        }
        #if DEBUG
        if (tls["skipVerify"] as? NSNumber)?.boolValue == true {
            rules[key] = DisabledTrustEvaluator()
            return
        }
        #endif
        let certificates = tls["certificates"] as? [String] ?? []
        let pins = tls["pins"] as? [String] ?? []
        if let old = rules[key] as? KRServerTrust, old.certificates == certificates, old.pins == pins { return }
        rules[key] = KRServerTrust(certificates: certificates, pins: pins)
    }

    override func serverTrustEvaluator(forHost host: String) throws -> ServerTrustEvaluating? {
        lock.lock(); defer { lock.unlock() }
        return rules[host.lowercased()]
    }
}

/// 额外信任的证书（自签名 / 内部 CA）+ 公钥固定；域名、有效期照常检查，系统信任的证书仍然有效
final class KRServerTrust: ServerTrustEvaluating {
    let certificates: [String]
    let pins: [String]
    private let anchors: [SecCertificate]

    init(certificates: [String], pins: [String]) {
        self.certificates = certificates
        self.pins = pins
        anchors = certificates.flatMap(KRServerTrust.parsePEM)
    }

    func evaluate(_ trust: SecTrust, forHost host: String) throws {
        SecTrustSetPolicies(trust, SecPolicyCreateSSL(true, host as CFString))
        if !anchors.isEmpty {
            SecTrustSetAnchorCertificates(trust, anchors as CFArray)
            SecTrustSetAnchorCertificatesOnly(trust, false)
        }
        var error: CFError?
        guard SecTrustEvaluateWithError(trust, &error) else {
            throw AFError.serverTrustEvaluationFailed(reason: .trustEvaluationFailed(error: error))
        }
        if pins.isEmpty { return }
        let chain = SecTrustCopyCertificateChain(trust) as? [SecCertificate] ?? []
        guard chain.contains(where: { KRServerTrust.pin(of: $0).map(pins.contains) ?? false }) else {
            throw AFError.serverTrustEvaluationFailed(reason: .customEvaluationFailed(error: PinMismatch(host: host)))
        }
    }

    private struct PinMismatch: LocalizedError {
        let host: String
        var errorDescription: String? { "\(host) 的公钥不在固定列表里" }
    }

    /// 一段 PEM 里可以有多张证书
    private static func parsePEM(_ pem: String) -> [SecCertificate] {
        pem.components(separatedBy: "-----BEGIN CERTIFICATE-----").dropFirst().compactMap { part in
            let body = part.components(separatedBy: "-----END CERTIFICATE-----")[0]
            guard let der = Data(base64Encoded: body, options: .ignoreUnknownCharacters) else { return nil }
            return SecCertificateCreateWithData(nil, der as CFData)
        }
    }

    /// `sha256/<Base64>`，与 Android、鸿蒙和 openssl 的算法一致：对完整的公钥结构（SPKI）求摘要。
    /// 系统只给出裸公钥，要按密钥类型补上固定的头部；不认识的类型返回 nil（视为不匹配）
    private static func pin(of certificate: SecCertificate) -> String? {
        guard let key = SecCertificateCopyKey(certificate),
              let raw = SecKeyCopyExternalRepresentation(key, nil) as Data?,
              let attrs = SecKeyCopyAttributes(key) as? [CFString: Any],
              let type = attrs[kSecAttrKeyType] as? String,
              let bits = (attrs[kSecAttrKeySizeInBits] as? NSNumber)?.intValue,
              let header = spkiHeaders["\(type == (kSecAttrKeyTypeRSA as String) ? "rsa" : "ec")\(bits)"] else { return nil }
        return "sha256/" + Data(SHA256.hash(data: Data(header) + raw)).base64EncodedString()
    }

    private static let spkiHeaders: [String: [UInt8]] = [
        "rsa2048": [0x30, 0x82, 0x01, 0x22, 0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00, 0x03, 0x82, 0x01, 0x0f, 0x00],
        "rsa3072": [0x30, 0x82, 0x01, 0xa2, 0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00, 0x03, 0x82, 0x01, 0x8f, 0x00],
        "rsa4096": [0x30, 0x82, 0x02, 0x22, 0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00, 0x03, 0x82, 0x02, 0x0f, 0x00],
        "ec256": [0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x02, 0x01, 0x06, 0x08, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00],
        "ec384": [0x30, 0x76, 0x30, 0x10, 0x06, 0x07, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x02, 0x01, 0x06, 0x05, 0x2b, 0x81, 0x04, 0x00, 0x22, 0x03, 0x62, 0x00],
    ]
}
