package com.carai.app.ui.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.json.asString
import com.carai.app.domain.assistant.AnswerSource
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.ConfirmState
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.ui.genui.render.RenderEnv
import com.carai.app.ui.genui.render.RenderNode
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.Chip
import com.carai.app.ui.common.HintText
import com.carai.app.uikit.components.LoadingDots
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

private val BUBBLE_MAX = 300.dp
private val TAIL = 4.dp

@Composable
internal fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        // Kuikly 的 Text 同时设背景和内边距时文字会贴边，背景放在外层
        Box(Modifier.widthIn(max = BUBBLE_MAX).clip(RoundedCornerShape(AppDimens.radiusCard, AppDimens.radiusCard, TAIL, AppDimens.radiusCard)).background(AppColors.brand).padding(horizontal = 14.dp, vertical = 10.dp)) {
            ReplyText(text, AppColors.textOnBrand)
        }
    }
}

@Composable
internal fun ThinkingBubble() = AssistantBubble { LoadingDots(color = AppColors.textSecondary) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReplyBubble(m: AssistantMessage.Reply, suggestions: List<String>, onSay: (String) -> Unit) {
    Reveal {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            AssistantBubble { ReplyText(m.text, if (m.failed) AppColors.danger else AppColors.textPrimary) }
            m.source?.let { SourceLabel(it) }
            if (suggestions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                suggestions.forEach { s -> Chip(s, selected = true) { onSay(s) } }
            }
        }
    }
}

/** 文字 + 动态卡片。卡片里的按钮和直接说出来一样，走同一套校验与确认 */
@Composable
internal fun CardBubble(m: AssistantMessage.Card, onAct: (FunctionCall, String) -> Unit) {
    val act by rememberUpdatedState(onAct)
    // 车控面板是旧 GenUI 演示专用的，助手的控车走确认卡片，见 ComponentRegistry.without
    val env = remember {
        RenderEnv(
            onAction = { action, label -> act(FunctionCall(action.tool, action.args.mapNotNull { (k, v) -> v.asString()?.let { k to it } }.toMap()), label) },
            controlPanel = { _, _ -> },
        )
    }
    Reveal {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            if (m.text.isNotEmpty()) AssistantBubble { ReplyText(m.text) }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(AppDimens.space4)) { RenderNode(m.node, m.data, env, "card-${m.id}") }
            SourceLabel(m.source)
        }
    }
}

/** 高风险操作：说清楚要做什么，用户点确认后才执行 */
@Composable
internal fun ConfirmBubble(m: AssistantMessage.Confirm, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Reveal {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(AppDimens.space4),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space3),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                val (icon, tint) = when (m.state) {
                    ConfirmState.DONE -> AppIcons.SUCCESS to AppColors.success
                    ConfirmState.FAILED -> AppIcons.ERROR to AppColors.danger
                    ConfirmState.CANCELLED -> AppIcons.INFO to AppColors.textSecondary
                    else -> AppIcons.SHIELD to AppColors.warning
                }
                AppIcon(icon, size = AppDimens.iconL, tint = tint)
                Text(m.title, Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.SemiBold))
            }
            when (m.state) {
                ConfirmState.WAITING, ConfirmState.RUNNING -> {
                    HintText(listOf(m.warning, tr("下一步会验证你的身份", "Next, you will be asked to verify your identity")).filter { it.isNotEmpty() }.joinToString(tr("。", ". ")))
                    val running = m.state == ConfirmState.RUNNING
                    Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                        AppButton(tr("取消", "Cancel"), Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Medium, enabled = !running, onClick = onCancel)
                        AppButton(tr("确认", "Confirm"), Modifier.weight(1f), size = ButtonSize.Medium, loading = running, onClick = onConfirm)
                    }
                }
                else -> HintText(m.result)
            }
        }
    }
}

@Composable
private fun AssistantBubble(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.widthIn(max = BUBBLE_MAX).clip(RoundedCornerShape(TAIL, AppDimens.radiusCard, AppDimens.radiusCard, AppDimens.radiusCard)).background(AppColors.cardBg).padding(horizontal = 14.dp, vertical = 10.dp),
        content = content,
    )
}

@Composable
private fun ReplyText(text: String, color: Color = AppColors.textPrimary) =
    Text(text, style = TextStyle(fontSize = AppFonts.body, color = color, lineHeight = 22.sp * AppFonts.scale))

@Composable
private fun SourceLabel(source: AnswerSource) = Text(
    if (source == AnswerSource.LOCAL) tr("本机识别", "On-device") else tr("由大模型生成，请注意核对", "AI-generated. Please check important details."),
    style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textHint),
)
