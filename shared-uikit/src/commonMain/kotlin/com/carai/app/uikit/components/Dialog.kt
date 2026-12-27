package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.uikit.components.overlay.OverlayLayer
import com.carai.app.uikit.components.overlay.animatedKeyboardHeight
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.focusWhenOpened
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.platform.LocalConfiguration
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

enum class DialogActionStyle { PRIMARY, NORMAL, DANGER }

/** 弹窗按钮。点击后不会自动关闭，由 [onClick] 决定（例如校验不通过就不关） */
@Immutable
class DialogAction(
    val text: String,
    val style: DialogActionStyle = DialogActionStyle.NORMAL,
    val enabled: Boolean = true,
    val loading: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 弹窗：宽度固定（不随文字长短变化），遮罩淡入、内容缩放淡入，退场相同。
 * 组件要一直留在组合里，用 [visible] 控制。只是确认 / 输入一句话时，用 `overlay.confirm` / `overlay.prompt` 更省事。
 * ```
 * AppDialog(show, onDismiss = { show = false }, title = "发现新版本", message = "…",
 *     actions = listOf(DialogAction("以后再说") { show = false }, DialogAction("立即更新", DialogActionStyle.PRIMARY) { update() }))
 * ```
 * @param actions 次要在前、主要在后。两个以内左右排列，三个及以上（或 [stackActions]）上下排列且主要的在最上
 * @param image 顶部通栏图片，自己给高度
 * @param content 标题与按钮之间的自定义内容，在 [message] 下面
 */
@Composable
fun AppDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    message: String? = null,
    actions: List<DialogAction> = emptyList(),
    stackActions: Boolean = actions.size > 2,
    dismissOnOutside: Boolean = true,
    dismissOnBack: Boolean = true,
    onHidden: () -> Unit = {},
    image: (@Composable () -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    OverlayLayer(visible, onDismiss, dismissOnOutside = dismissOnOutside, dismissOnBack = dismissOnBack, onHidden = onHidden) { presence ->
        val maxTextHeight = (LocalConfiguration.current.pageViewHeight * MAX_TEXT_HEIGHT).dp
        Box(Modifier.fillMaxSize().padding(bottom = animatedKeyboardHeight()), contentAlignment = Alignment.Center) {
            Column(
                modifier.padding(horizontal = 36.dp).graphicsLayer {
                    alpha = presence.value
                    scaleX = 0.88f + 0.12f * presence.value
                    scaleY = scaleX
                }.widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusSheet)).background(AppColors.floatBg).blockTouches(),
            ) {
                image?.invoke()
                Column(Modifier.fillMaxWidth().padding(AppDimens.space5).padding(top = AppDimens.space1), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    if (title != null) Text(
                        title, Modifier.fillMaxWidth().focusWhenOpened(),
                        style = TextStyle(fontSize = AppFonts.title, lineHeight = AppFonts.title * 1.35f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    )
                    if (!message.isNullOrEmpty()) DialogMessage(message, maxTextHeight)
                    content?.invoke(this)
                    if (actions.isNotEmpty()) DialogActions(actions, stackActions)
                }
            }
        }
    }
}

/** 短文案居中；长文案（协议、更新说明）左对齐，超高时可滚动 */
@Composable
private fun DialogMessage(message: String, maxHeight: Dp) {
    val long = message.length > LONG_MESSAGE || '\n' in message
    val text: @Composable () -> Unit = {
        Text(
            message, Modifier.fillMaxWidth(),
            style = TextStyle(fontSize = AppFonts.body, lineHeight = AppFonts.body * 1.5f, color = AppColors.textBody, textAlign = if (long) TextAlign.Start else TextAlign.Center),
        )
    }
    if (message.length > SCROLL_MESSAGE) LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight)) { item { text() } } else text()
}

@Composable
private fun DialogActions(actions: List<DialogAction>, stacked: Boolean) {
    val button: @Composable (DialogAction, Modifier) -> Unit = { a, m ->
        val variant = when (a.style) {
            DialogActionStyle.PRIMARY -> ButtonVariant.Primary
            DialogActionStyle.NORMAL -> ButtonVariant.Secondary
            DialogActionStyle.DANGER -> ButtonVariant.Danger
        }
        AppButton(a.text, m, variant = variant, enabled = a.enabled, loading = a.loading, onClick = a.onClick)
    }
    if (stacked) Column(Modifier.fillMaxWidth().padding(top = AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        actions.asReversed().forEach { button(it, Modifier.fillMaxWidth()) }
    } else Row(Modifier.fillMaxWidth().padding(top = AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        actions.forEach { button(it, Modifier.weight(1f)) }
    }
}

private const val MAX_TEXT_HEIGHT = 0.45f
private const val LONG_MESSAGE = 44
private const val SCROLL_MESSAGE = 240
