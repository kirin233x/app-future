import Foundation

/// 边收边处理响应体：流式响应逐段回传，断点续传直接写进文件（系统的下载任务失败时会丢掉已下载的内容，所以不用它）。
/// 只在 [KRAlamofireClient] 给它的串行队列里调用。
final class KRStreamSink {
    private let file: URL?
    private let appendFrom: Int64
    private let wantProgress: Bool
    private let emit: ([String: Any]) -> Void

    private var started = false
    private var handle: FileHandle?
    private var written: Int64 = 0
    private var total: Int64 = -1
    private var lastEmit: Int64 = 0
    /// 非 2xx 的内容：不写文件、不分段回传，结束时一起返回
    private(set) var errorBody = Data()

    /// savePath 为空表示流式响应
    init(savePath: String?, appendFrom: Int64, wantProgress: Bool, emit: @escaping ([String: Any]) -> Void) {
        file = savePath.map { URL(fileURLWithPath: $0) }
        self.appendFrom = appendFrom
        self.wantProgress = wantProgress
        self.emit = emit
    }

    func receive(_ data: Data, response: HTTPURLResponse?, headers: [String: String]) throws {
        guard let response = response, (200...299).contains(response.statusCode) else {
            errorBody.append(data)
            return
        }
        try start(response, headers: headers)
        guard file != nil else {
            emit(["event": "chunk", "bodyBase64": data.base64EncodedString()])
            return
        }
        try handle?.write(contentsOf: data)
        written += Int64(data.count)
        if wantProgress, written - lastEmit > 64 * 1024 || written == total {
            lastEmit = written
            emit(["event": "progress", "bytes": written, "total": total])
        }
    }

    /// 收到第一段内容，或没有内容就结束时调用
    func start(_ response: HTTPURLResponse, headers: [String: String]) throws {
        if started { return }
        started = true
        if let file = file { try open(file, response) }
        emit(["event": "headers", "headers": headers])
    }

    func close() {
        try? handle?.close()
        handle = nil
    }

    private func open(_ file: URL, _ response: HTTPURLResponse) throws {
        let fm = FileManager.default
        try fm.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if !fm.fileExists(atPath: file.path), !fm.createFile(atPath: file.path, contents: nil) {
            throw CocoaError(.fileWriteUnknown)
        }
        let h = try FileHandle(forWritingTo: file)
        handle = h
        // 服务端按要求的位置返回时接着写，返回完整内容时从头写
        if response.statusCode == 206 {
            let range = response.value(forHTTPHeaderField: "Content-Range") ?? ""
            guard range.hasPrefix("bytes \(appendFrom)-"), try h.seekToEnd() >= UInt64(appendFrom) else { throw CocoaError(.fileReadCorruptFile) }
            written = appendFrom
        }
        try h.truncate(atOffset: UInt64(written))
        try h.seek(toOffset: UInt64(written))
        lastEmit = written
        if response.expectedContentLength >= 0 { total = written + response.expectedContentLength }
    }
}
