package com.carai.app.domain.realtime

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.asString
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketState
import com.carai.app.domain.message.AppMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** 服务端实时消息：`{"type":"vehicle_status","data":{...}}` */
data class RealtimeMessage(val type: String, val data: JsonElement?) {
    companion object {
        /** 车况变了，内容以接口为准，收到后重新拉取 */
        const val VEHICLE_STATUS = "vehicle_status"
        /** 新消息，data 为 [AppMessage] */
        const val MESSAGE = "message"

        fun parse(text: String): RealtimeMessage? {
            val o = runCatching { AppJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            return RealtimeMessage(o["type"].asString() ?: return null, o["data"])
        }
    }
}

/**
 * 按类型分发长连接消息。推送只表示「有变化」，内容以接口为准，所以不怕重复和乱序：
 * [onVehicleChanged]、[onUnreadChanged] 在连上（补断开期间漏掉的）和收到对应消息时调用，正在执行时又来几次只再执行一次。
 * [onMessage] 每条站内消息调用一次。
 */
class RealtimeDispatcher(
    private val socket: SocketClient,
    private val onMessage: (AppMessage) -> Unit = {},
    private val onUnreadChanged: suspend () -> Unit = {},
    private val onVehicleChanged: suspend () -> Unit,
) {
    suspend fun run(): Nothing = coroutineScope {
        val vehicle = merged(onVehicleChanged)
        val unread = merged(onUnreadChanged)
        launch { socket.state.collect { if (it == SocketState.CONNECTED) { vehicle(); unread() } } }
        socket.messages.collect { text ->
            val m = RealtimeMessage.parse(text)
            when (m?.type) {
                RealtimeMessage.VEHICLE_STATUS -> vehicle()
                RealtimeMessage.MESSAGE -> runCatching { AppJson.decodeFromJsonElement(AppMessage.serializer(), m.data!!) }.getOrNull()?.let { onMessage(it); unread() }
                else -> Unit
            }
        }
    }

    private fun CoroutineScope.merged(refresh: suspend () -> Unit): () -> Unit {
        val changed = Channel<Unit>(Channel.CONFLATED)
        launch { for (x in changed) refresh() }
        return { changed.trySend(Unit) }
    }
}
