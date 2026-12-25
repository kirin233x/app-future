package com.carai.app.ui.genui.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.ui.genui.chat.ChatController
import com.carai.app.ui.genui.chat.PanelState
import com.carai.app.domain.genui.action.ControlPhase
import com.carai.app.domain.genui.action.ControlState
import com.carai.app.domain.genui.tools.Risk
import com.carai.app.domain.genui.tools.ToolRegistry
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 业务大组件：车控面板。模型只能整体放置并指定要执行的指令，
 * 内部的确认、发送、唤醒、执行、结果展示逻辑全部写死在这里。
 */
@Composable
fun VehicleControlPanel(controller: ChatController, command: String?, panelKey: String) {
    val panel = controller.panel(panelKey)
    val state = panel.state.value

    // 首次出现时自动执行模型指定的指令（低风险直接执行，高风险进入确认）
    LaunchedEffect(panelKey) {
        if (command != null && !panel.autoStarted) {
            panel.autoStarted = true
            controller.runCommand(panel, command)
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusBlock)).background(Tokens.subtleBg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("车控", color = Tokens.textPrimary, fontSize = Tokens.titleSize, fontWeight = FontWeight.Bold)
            Box(Modifier.width(6.dp))
            Text("我的爱车 · 远程控制", color = Tokens.textSecondary, fontSize = 12.sp * AppFonts.scale)
        }

        state?.let { StatusArea(controller, panel, it) }

        val busy = state?.phase in setOf(ControlPhase.SENDING, ControlPhase.WAKING, ControlPhase.EXECUTING)
        ToolRegistry.CONTROL_COMMANDS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cmd ->
                    val selected = state?.command?.id == cmd.id
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Tokens.brandSoft else Tokens.cardBg)
                            .border(1.dp, if (selected) Tokens.brand else Tokens.divider, RoundedCornerShape(10.dp))
                            .then(if (!busy) Modifier.clickableNoIndication { controller.runCommand(panel, cmd.id) } else Modifier)
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(cmd.label, color = if (busy && !selected) Tokens.textSecondary else Tokens.textPrimary, fontSize = 14.sp * AppFonts.scale)
                        Text(
                            if (cmd.risk == Risk.HIGH) "需确认" else "直接执行",
                            color = if (cmd.risk == Risk.HIGH) Tokens.warning else Tokens.textSecondary,
                            fontSize = 11.sp * AppFonts.scale,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusArea(controller: ChatController, panel: PanelState, state: ControlState) {
    when (state.phase) {
        ControlPhase.AWAIT_CONFIRM -> ConfirmCard(state, onConfirm = { panel.machine?.confirm() }, onCancel = { panel.machine?.cancel() })
        ControlPhase.SENDING, ControlPhase.WAKING, ControlPhase.EXECUTING -> ProgressSteps(state)
        ControlPhase.SUCCESS -> GStatusBadge("normal", state.message)
        ControlPhase.FAILED -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GStatusBadge("danger", state.message)
            DemoButton("重试", primary = false) { controller.runCommand(panel, state.command.id) }
        }
        ControlPhase.CANCELLED -> GStatusBadge("warning", "已取消「${state.command.label}」")
        ControlPhase.IDLE -> {}
    }
}

/** 高风险指令的确认卡片 */
@Composable
private fun ConfirmCard(state: ControlState, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Tokens.warningSoft)
            .border(1.dp, Tokens.warning, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("确认执行「${state.command.label}」？", color = Tokens.textPrimary, fontSize = 16.sp * AppFonts.scale, fontWeight = FontWeight.Bold)
        Text("这是高风险操作，执行前请确认车辆周围安全。", color = Tokens.textBody, fontSize = Tokens.captionSize)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoButton("取消", primary = false, modifier = Modifier.weight(1f), onClick = onCancel)
            DemoButton("确认执行", danger = true, modifier = Modifier.weight(1f), onClick = onConfirm)
        }
    }
}

@Composable
private fun ProgressSteps(state: ControlState) {
    val steps = listOf(ControlPhase.SENDING to "发送指令", ControlPhase.WAKING to "唤醒车辆", ControlPhase.EXECUTING to "车辆执行")
    val current = steps.indexOfFirst { it.first == state.phase }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Tokens.cardBg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Tokens.brand, strokeWidth = 2.dp)
            Box(Modifier.width(8.dp))
            Text("${state.command.label}：${state.message}…", color = Tokens.textPrimary, fontSize = 14.sp * AppFonts.scale)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { i, (_, label) ->
                val color = when {
                    i < current -> Tokens.normal
                    i == current -> Tokens.brand
                    else -> Tokens.textSecondary
                }
                Text((if (i < current) "✓ " else "") + label, color = color, fontSize = 12.sp * AppFonts.scale, modifier = Modifier.weight(1f))
            }
        }
    }
}
