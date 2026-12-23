package com.carai.app.domain.realtime

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.asString
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** 服务端实时消息：`{"type":"vehicle_status","data":{...}}` */
data class RealtimeMessage(val type: String, val data: JsonElement?) {
    companion object {
        /** 车况变了，内容以接口为准，收到后重新拉取 */
        const val VEHICLE_STATUS = "vehicle_status"

        fun parse(text: String): RealtimeMessage? {
            val o = runCatching { AppJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            return RealtimeMessage(o["type"].asString() ?: return null, o["data"])
        }
    }
}

/** 按类型分发长连接消息。[onVehicleChanged] 在连上（补断开期间漏掉的变化）和收到车况消息时调用 */
class RealtimeDispatcher(private val socket: SocketClient, private val onVehicleChanged: suspend () -> Unit) {
    suspend fun run(): Nothing = coroutineScope {
        launch { socket.state.collect { if (it == SocketState.CONNECTED) onVehicleChanged() } }
        socket.messages.collect { text ->
            when (RealtimeMessage.parse(text)?.type) {
                RealtimeMessage.VEHICLE_STATUS -> onVehicleChanged()
                else -> Unit
            }
        }
    }
}
