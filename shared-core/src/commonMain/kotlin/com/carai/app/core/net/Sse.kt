package com.carai.app.core.net

/** 服务端推送的一条事件。[data] 有多行时用换行连接 */
data class SseEvent(val data: String, val event: String = "message", val id: String? = null)

/**
 * SSE（text/event-stream）解析。按字节切行再解码：网络分包可能把一个汉字切成两半。
 * 不认识的行直接忽略，所以混进来的 JSON 错误内容不会变成事件。
 */
internal class SseParser(private val onEvent: (SseEvent) -> Unit) {
    private var line = ByteArray(256)
    private var length = 0
    private val data = mutableListOf<String>()
    private var event = ""
    private var id: String? = null

    /** 重新发送请求时，丢掉上一次没收完的内容 */
    fun reset() {
        length = 0
        data.clear()
        event = ""
        id = null
    }

    fun feed(bytes: ByteArray) = bytes.forEach { b ->
        if (b == '\n'.code.toByte()) {
            endLine()
        } else {
            if (length == line.size) line = line.copyOf(length * 2)
            line[length++] = b
        }
    }

    /** 连接结束。有的服务端最后一条后面没有空行 */
    fun finish() {
        endLine()
        dispatch()
    }

    private fun endLine() {
        val text = line.decodeToString(0, length).removeSuffix("\r")
        length = 0
        if (text.isEmpty()) return dispatch()
        val value = text.substringAfter(':', "").removePrefix(" ")
        when (text.substringBefore(':')) {
            "data" -> data += value
            "event" -> event = value
            "id" -> id = value
        }
    }

    private fun dispatch() {
        if (data.isNotEmpty()) onEvent(SseEvent(data.joinToString("\n"), event.ifEmpty { "message" }, id))
        data.clear()
        event = ""
    }
}
