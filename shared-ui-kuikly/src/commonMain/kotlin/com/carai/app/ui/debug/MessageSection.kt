package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.Ids
import com.carai.app.domain.AppGraph
import com.carai.app.domain.message.AppMessage
import com.carai.app.domain.message.Delivery
import com.carai.app.domain.message.MessageType
import com.carai.app.ui.demo.Output
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 调试面板的通知联调：模拟从长连接收到一条消息，看按现在的通知设置会怎么处理、为什么 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageSection(graph: AppGraph) {
    val scope = rememberSafeScope()
    var type by remember { mutableStateOf(MessageType.VEHICLE_REMINDER) }
    var out by remember { mutableStateOf("") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MessageType.entries.forEach { t -> Chip(t.title, selected = t == type) { type = t } }
    }
    AppButton("模拟收到一条", Modifier.fillMaxWidth()) {
        scope.launch {
            val now = graph.core.clock.nowMillis()
            val message = AppMessage("debug-${Ids.uuid()}", type.id, "测试：${type.title}", "这是调试面板发的测试消息", createdAtMillis = now)
            val reason = graph.message.messages.explain(message)
            graph.message.messages.receive(message)
            out = listOfNotNull(
                "处理：${deliveryName(reason.delivery)}",
                "原因：${reason.text}",
                "系统没有允许通知，不会弹出来".takeIf { reason.delivery == Delivery.ALERT && !graph.core.notifications.isAllowed() },
            ).joinToString("\n")
        }
    }
    if (out.isNotEmpty()) Output(out)
}

private fun deliveryName(d: Delivery) = when (d) {
    Delivery.ALERT -> "弹通知"
    Delivery.QUIET -> "只进消息中心"
    Delivery.DROP -> "丢弃"
}
