// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRHttpModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.nativeArgs
import com.carai.app.core.bridge.nativeMap
import com.carai.app.core.bridge.parseNativeObject
import kotlinx.serialization.json.JsonObject

internal object HttpProtocol {
    const val MODULE = "KRHttpModule"
    const val VERSION = 1

    fun request(native: NativeChannel, id: String, method: String, url: String, headers: Map<String, Any?>, timeout: Long, bodyBase64: String? = null, multipart: List<RequestPart>? = null, downloadTo: String? = null, progress: Boolean, tls: RequestTls? = null, appendFrom: Long? = null, stream: Boolean, onEvent: (RequestEvent) -> Unit): () -> Unit =
        native.call(MODULE, "request", nativeArgs("id" to id, "method" to method, "url" to url, "headers" to headers, "timeout" to timeout, "bodyBase64" to bodyBase64, "multipart" to multipart?.map { it.toMap() }, "downloadTo" to downloadTo, "progress" to progress, "tls" to tls?.toMap(), "appendFrom" to appendFrom, "stream" to stream)) { raw ->
            val event = requestEvent(NativeResult(parseNativeObject(raw)))
            onEvent(event)
            event.last
        }

    private fun requestEvent(r: NativeResult): RequestEvent = try {
        when {
            r.str("event") == "progress" -> RequestEvent.Progress(r)
            r.str("event") == "headers" -> RequestEvent.Headers(r)
            r.str("event") == "chunk" -> RequestEvent.Chunk(r)
            r.str("event") == "complete" -> RequestEvent.Complete(r)
            r.str("event") == "error" -> RequestEvent.Error(r)
            else -> RequestEvent.Broken("不认识的事件 ${r.str("event")}")
        }
    } catch (e: NativeException) {
        RequestEvent.Broken(e.message.orEmpty())
    }

    /** [last]：之后不会再有回调 */
    sealed class RequestEvent(val last: Boolean) {
        class Progress(r: NativeResult) : RequestEvent(false) {
            val bytes: Long = r.longField("bytes")
            val total: Long = r.longField("total", -1L)  // 未知 -1
        }
        class Headers(r: NativeResult) : RequestEvent(false) {
            val headers: JsonObject = r.objectField("headers")
        }
        class Chunk(r: NativeResult) : RequestEvent(false) {
            val bodyBase64: String = r.stringField("bodyBase64")
        }
        class Complete(r: NativeResult) : RequestEvent(true) {
            val status: Int = r.intField("status")
            val headers: JsonObject = r.objectField("headers")
            val bodyBase64: String = r.stringField("bodyBase64")
            val savedPath: String? = r.optional("savedPath") { stringField(it) }
        }
        class Error(r: NativeResult) : RequestEvent(true) {
            val code: String = r.stringField("code")
            val message: String = r.stringField("message", "")
        }
        class Broken(val reason: String) : RequestEvent(true)  // 原生没有按协议返回
    }

    class RequestPart(val name: String, val value: String? = null, val filePath: String? = null, val fileName: String? = null, val contentType: String? = null) {
        fun toMap() = nativeMap("name" to name, "value" to value, "filePath" to filePath, "fileName" to fileName, "contentType" to contentType)
    }

    class RequestTls(val certificates: List<Any?>, val pins: List<Any?>, val skipVerify: Boolean) {
        fun toMap() = nativeMap("certificates" to certificates, "pins" to pins, "skipVerify" to skipVerify)
    }

    object RequestErrors {
        const val TIMEOUT = "timeout"  // 超时
        const val CANCELLED = "cancelled"  // 已取消
        const val NETWORK = "network"  // 连不上或中断
        const val IO = "io"  // 读写文件失败
        const val INVALID = "invalid"  // 地址或参数不合法（鸿蒙归入 network）
        const val TLS = "tls"  // 证书不可信
    }

    fun cancel(native: NativeChannel, id: String) =
        native.post(MODULE, "cancel", nativeArgs("id" to id))
}
