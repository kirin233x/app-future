package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.uikit.components.overlay.AnchoredPopup
import com.carai.app.uikit.components.overlay.OverlayAnchor
import com.carai.app.uikit.components.overlay.PopupAlign
import com.carai.app.uikit.components.overlay.PopupSide
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.DarkPalette
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 气泡卡片：锚定在组件旁、带箭头，自动选上下方向且不出屏。放说明、小表单等自定义内容。
 * ```
 * val anchor = rememberOverlayAnchor()
 * AppIcon(AppIcons.QUESTION, Modifier.overlayAnchor(anchor).throttleClick { show = true })
 * AppPopover(show, anchor, onDismiss = { show = false }) { Text("…") }
 * ```
 */
@Composable
fun AppPopover(
    visible: Boolean,
    anchor: OverlayAnchor,
    onDismiss: () -> Unit,
    side: PopupSide = PopupSide.TOP,
    containerColor: Color = AppColors.floatBg,
    maxWidth: Dp = 280.dp,
    onHidden: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    AnchoredPopup(visible, anchor, onDismiss, containerColor, side, PopupAlign.CENTER, arrow = true, onHidden = onHidden) {
        Box(Modifier.widthIn(max = maxWidth).padding(AppDimens.space3)) { content() }
    }
}

/** 文字提示：深色气泡，点任意处或 [autoHideMillis] 后消失 */
@Composable
fun AppTooltip(visible: Boolean, anchor: OverlayAnchor, text: String, onDismiss: () -> Unit, side: PopupSide = PopupSide.TOP, autoHideMillis: Long = 4000) {
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(visible, text) {
        if (visible) { delay(autoHideMillis); dismiss() }
    }
    AppPopover(visible, anchor, onDismiss, side, containerColor = AppColors.inverseBg.copy(alpha = 1f), maxWidth = 260.dp) {
        Text(text, style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.45f, color = DarkPalette.textPrimary))
    }
}

/** 下拉菜单的一项。[divider] = true 时在它上面画分组线 */
data class MenuItem(
    val text: String,
    val icon: IconData? = null,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val divider: Boolean = false,
)

/**
 * 下拉菜单：锚定在按钮旁，左 / 右边缘自动与按钮对齐。选中后自动调 [onDismiss]。
 * ```
 * AppMenu(show, anchor, listOf(MenuItem("编辑", AppIcons.EDIT), MenuItem("删除", AppIcons.DELETE, destructive = true)), onDismiss = { show = false }) { index -> … }
 * ```
 */
@Composable
fun AppMenu(
    visible: Boolean,
    anchor: OverlayAnchor,
    items: List<MenuItem>,
    onDismiss: () -> Unit,
    width: Dp = 172.dp,
    side: PopupSide = PopupSide.BOTTOM,
    onSelect: (Int) -> Unit,
) {
    AnchoredPopup(visible, anchor, onDismiss, AppColors.floatBg, side, PopupAlign.AUTO, arrow = false) {
        val row: @Composable (Int) -> Unit = { i ->
            if (items[i].divider && i > 0) AppDivider(Modifier.padding(vertical = AppDimens.space1))
            MenuRow(items[i], items.any { it.selected }) { onDismiss(); onSelect(i) }
        }
        if (items.size > MAX_STATIC_ITEMS) LazyColumn(Modifier.width(width).heightIn(max = 340.dp).padding(vertical = AppDimens.space1)) { items(items.size) { row(it) } }
        else Column(Modifier.width(width).padding(vertical = AppDimens.space1)) { items.indices.forEach { row(it) } }
    }
}

@Composable
private fun MenuRow(item: MenuItem, selectable: Boolean, onClick: () -> Unit) {
    val color = when {
        !item.enabled -> AppColors.disabled
        item.destructive -> AppColors.danger
        item.selected -> AppColors.brand
        else -> AppColors.textPrimary
    }
    Row(
        Modifier.fillMaxWidth().height(46.dp).throttleClick(enabled = item.enabled, onClick = onClick).padding(horizontal = AppDimens.space4),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3),
    ) {
        if (item.icon != null) AppIcon(item.icon, tint = color)
        Text(item.text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.body, color = color))
        if (selectable && item.selected) AppIcon(AppIcons.CHECK, size = AppDimens.iconS, tint = AppColors.brand)
    }
}

private const val MAX_STATIC_ITEMS = 7
