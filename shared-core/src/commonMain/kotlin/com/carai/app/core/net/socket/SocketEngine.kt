package com.carai.app.core.net.socket

/** 一次连接的参数 */
data class SocketRequest(val url: String, val headers: Map<String, String> = emptyMap())

sealed interface SocketEvent {
    data object Open : SocketEvent
    data class Text(val text: String) : SocketEvent
    /** 正常关闭；[code] 见 RFC 6455，4000 以上由业务定义 */
    data class Closed(val code: Int, val reason: String = "") : SocketEvent
    data class Failed(val message: String) : SocketEvent
}

/** 一条连接。[SocketEvent.Closed] / [SocketEvent.Failed] 之后不再有事件 */
interface SocketConnection {
    fun send(text: String)
    fun close()
}

/** SPI：原生 KRSocketModule（OkHttp / URLSessionWebSocketTask / 鸿蒙 webSocket）。只收发文本帧，业务用 [SocketClient] */
interface SocketEngine {
    fun open(request: SocketRequest, onEvent: (SocketEvent) -> Unit): SocketConnection
}

/** 单测：记录每条连接，手动推事件。[autoOpen] = true 时连接立即成功 */
class FakeSocketEngine(var autoOpen: Boolean = true) : SocketEngine {
    class Connection(val request: SocketRequest, val emit: (SocketEvent) -> Unit) : SocketConnection {
        val sent = mutableListOf<String>()
        var closed = false
        override fun send(text: String) { sent += text }
        override fun close() { closed = true }
    }

    val connections = mutableListOf<Connection>()
    val last: Connection get() = connections.last()

    override fun open(request: SocketRequest, onEvent: (SocketEvent) -> Unit): SocketConnection =
        Connection(request, onEvent).also {
            connections += it
            if (autoOpen) onEvent(SocketEvent.Open)
        }
}
