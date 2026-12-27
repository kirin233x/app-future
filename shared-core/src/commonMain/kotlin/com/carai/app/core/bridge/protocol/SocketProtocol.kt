// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSocketModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.nativeArgs
import com.carai.app.core.bridge.parseNativeObject

internal object SocketProtocol {
    const val MODULE = "KRSocketModule"
    const val VERSION = 1

    fun open(native: NativeChannel, id: String, url: String, headers: Map<String, Any?>, onEvent: (OpenEvent) -> Unit): () -> Unit =
        native.call(MODULE, "open", nativeArgs("id" to id, "url" to url, "headers" to headers)) { raw ->
            val event = openEvent(NativeResult(parseNativeObject(raw)))
            onEvent(event)
            event.last
        }

    private fun openEvent(r: NativeResult): OpenEvent = try {
        when {
            r.str("event") == "progress" && r.str("type") == "open" -> OpenEvent.Opened
            r.str("event") == "progress" && r.str("type") == "text" -> OpenEvent.Text(r)
            r.str("event") == "complete" -> OpenEvent.Closed(r)
            r.str("event") == "error" -> OpenEvent.Failed(r)
            else -> OpenEvent.Broken("不认识的事件 ${r.str("event")}")
        }
    } catch (e: NativeException) {
        OpenEvent.Broken(e.message.orEmpty())
    }

    /** [last]：之后不会再有回调 */
    sealed class OpenEvent(val last: Boolean) {
        data object Opened : OpenEvent(false)
        class Text(r: NativeResult) : OpenEvent(false) {
            val text: String = r.stringField("text")
        }
        class Closed(r: NativeResult) : OpenEvent(true) {
            val code: Int = r.intField("code")  // WebSocket 关闭码
            val reason: String = r.stringField("reason", "")
        }
        class Failed(r: NativeResult) : OpenEvent(true) {
            val message: String = r.stringField("message", "")
        }
        class Broken(val reason: String) : OpenEvent(true)  // 原生没有按协议返回
    }

    fun send(native: NativeChannel, id: String, text: String) =
        native.post(MODULE, "send", nativeArgs("id" to id, "text" to text))

    fun close(native: NativeChannel, id: String) =
        native.post(MODULE, "close", nativeArgs("id" to id))
}
