package com.carai.app.android.module

import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** WebSocket Module（OkHttp，异步多次）。协议见 docs/modules/bridge.md。重连、心跳在共享层的 SocketClient，这里只管一条连接 */
class KRSocketModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        val id = a.optString("id")
        when (method) {
            "open" -> open(id, a, callback)
            "send" -> sockets[id]?.send(a.optString("text"))
            "close" -> sockets.remove(id)?.close(1000, null)
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun open(id: String, a: JSONObject, callback: ((Any?) -> Unit)?) {
        val request = try {
            Request.Builder().url(a.optString("url")).apply {
                a.optJSONObject("headers")?.let { h -> h.keys().forEach { k -> header(k, h.optString(k)) } }
            }.build()
        } catch (e: IllegalArgumentException) {
            ModuleSupport.reply(callback, JSONObject().put("event", "error").put("message", e.message))
            return
        }
        sockets[id] = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) =
                ModuleSupport.reply(callback, JSONObject().put("event", "progress").put("type", "open"))

            override fun onMessage(webSocket: WebSocket, text: String) =
                ModuleSupport.reply(callback, JSONObject().put("event", "progress").put("type", "text").put("text", text))

            /** 对端发起关闭：必须回应 close，否则 OkHttp 会一直占着连接 */
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                sockets.remove(id)
                ModuleSupport.reply(callback, JSONObject().put("event", "complete").put("code", code).put("reason", reason))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                sockets.remove(id)
                val message = response?.let { "HTTP ${it.code}" } ?: t.message ?: t.javaClass.simpleName
                ModuleSupport.reply(callback, JSONObject().put("event", "error").put("message", message))
            }
        })
    }

    companion object {
        const val MODULE_NAME = "KRSocketModule"
        private val sockets = ConcurrentHashMap<String, WebSocket>()
        private val client by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build() }
    }
}
