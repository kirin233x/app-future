package com.carai.app.ui.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.asString
import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.assistant.AnswerSource
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.ConfirmState
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.ui.common.HintText
import com.carai.app.ui.contract.ModuleViews
import com.carai.app.ui.genui.render.RenderEnv
import com.carai.app.ui.genui.render.RenderNode
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.components.LoadingDots
import com.carai.app.uikit.components.MarkdownText
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.i18n.AppFormats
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
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.datetime.Instant

private val BUBBLE_MAX = 300.dp
private val TAIL = 4.dp

@Composable
internal fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        // Kuikly 的 Text 同时设背景和内边距时文字会贴边，背景放在外层
        Box(Modifier.widthIn(max = BUBBLE_MAX).clip(RoundedCornerShape(AppDimens.radiusCard, AppDimens.radiusCard, TAIL, AppDimens.radiusCard)).background(AppColors.brand).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(text, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textOnBrand, lineHeight = 22.sp * AppFonts.scale))
        }
    }
}

@Composable
internal fun ThinkingBubble(doing: String) = AssistantBubble {
    LoadingDots(color = AppColors.textSecondary)
    if (doing.isNotEmpty()) HintText(doing)
}

/** 助手的一条回答：几块按顺序排，正文是 Markdown，卡片单独一块底色。旧的一句话、默认卡片也按块显示。[rich] 为 false 时正文只显示文字 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnswerBubble(m: AssistantMessage, streaming: Boolean, suggestions: List<String>, onSay: (String) -> Unit, onRetry: () -> Unit = {}, rich: Boolean = true, onAct: (FunctionCall, String) -> Unit) {
    val act by rememberUpdatedState(onAct)
    val env = remember {
        RenderEnv({ action, label -> act(FunctionCall(action.tool, action.args.mapNotNull { (k, v) -> v.asString()?.let { k to it } }.toMap()), label) }, ModuleViews.cards)
    }
    val blocks = m.blocks
    Reveal {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            blocks.forEachIndexed { i, b ->
                key(b.id) {
                    when (b) {
                        is MessageBlock.Text -> AssistantBubble {
                            val color = if ((m as? AssistantMessage.Reply)?.failed == true) AppColors.danger else AppColors.textPrimary
                            if (rich) MarkdownText(b.markdown, streaming = streaming && i == blocks.lastIndex, color = color)
                            else Text(remember(b.markdown) { Markdown.plainText(b.markdown) }, style = TextStyle(fontSize = AppFonts.body, color = color, lineHeight = 22.sp * AppFonts.scale))
                        }
                        is MessageBlock.Card -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(AppDimens.space4)) { RenderNode(b.node, b.data, env, "card-${m.id}-${b.id}") }
                        is MessageBlock.Pending -> AssistantBubble { LoadingDots(color = AppColors.textSecondary) }
                        is MessageBlock.Broken -> HintText(b.reason)
                    }
                }
            }
            source(m)?.let { SourceLabel(it, unchecked = blocks.any { b -> b is MessageBlock.Text && b.unchecked }) }
            (m as? AssistantMessage.Answer)?.pastAt?.let { HintText(i18n("assistant_past_at", AppFormats.current.dateTime(Instant.fromEpochMilliseconds(it)))) }
            if ((m as? AssistantMessage.Answer)?.stopped == true) HintText(i18n("assistant_stopped"))
            if ((m as? AssistantMessage.Answer)?.canRetry == true) AppButton(i18n("assistant_retry_part"), variant = ButtonVariant.Secondary, size = ButtonSize.Small, onClick = onRetry)
            if (suggestions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                suggestions.forEach { s -> Chip(s, selected = true) { onSay(s) } }
            }
        }
    }
}

private fun source(m: AssistantMessage): AnswerSource? = when (m) {
    is AssistantMessage.Reply -> m.source
    is AssistantMessage.Card -> m.source
    is AssistantMessage.Answer -> m.source.takeIf { m.done }
    else -> null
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
                    HintText(listOf(m.warning, i18n("assistant_will_verify")).filter { it.isNotEmpty() }.joinToString(i18n("assistant_sentence_end")))
                    val running = m.state == ConfirmState.RUNNING
                    Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                        AppButton(i18n("assistant_cancel"), Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Medium, enabled = !running, onClick = onCancel)
                        AppButton(i18n("assistant_confirm"), Modifier.weight(1f), size = ButtonSize.Medium, loading = running, onClick = onConfirm)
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
private fun SourceLabel(source: AnswerSource, unchecked: Boolean) = Text(
    if (source == AnswerSource.LOCAL) i18n("assistant_on_device") else if (unchecked) i18n("assistant_numbers_unchecked") else i18n("assistant_ai_generated"),
    style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textHint),
)
