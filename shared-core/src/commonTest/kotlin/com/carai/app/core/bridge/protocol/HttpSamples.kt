// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRHttpModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object HttpSamples {
    const val REQUEST_PARAMS = """{"id": "r1", "method": "POST", "url": "https://example.com/a", "headers": {"A": "1"}, "timeout": 30, "bodyBase64": "b2s=", "multipart": [{"name": "file", "filePath": "/a.jpg", "fileName": "a.jpg", "contentType": "image/jpeg"}], "downloadTo": "/d/a.zip", "progress": true, "tls": {"certificates": ["PEM"], "pins": ["sha256/x"], "skipVerify": false}, "appendFrom": 0, "stream": false}"""
    const val REQUEST_PROGRESS = """{"event": "progress", "bytes": 5, "total": 10}"""
    const val REQUEST_HEADERS = """{"event": "headers", "headers": {"Content-Type": "text/plain"}}"""
    const val REQUEST_CHUNK = """{"event": "chunk", "bodyBase64": "b2s="}"""
    const val REQUEST_COMPLETE = """{"event": "complete", "status": 200, "headers": {"Content-Type": "text/plain"}, "bodyBase64": "b2s=", "savedPath": "/d/a.zip"}"""
    const val REQUEST_ERROR = """{"event": "error", "code": "tls", "message": "untrusted"}"""
    const val CANCEL_PARAMS = """{"id": "r1"}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRHttpModule.request") { _, emit -> emit(REQUEST_PROGRESS); emit(REQUEST_HEADERS); emit(REQUEST_CHUNK); emit(REQUEST_COMPLETE) }
}
