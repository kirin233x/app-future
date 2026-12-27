package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.focusWhenOpened
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/** ActionSheet 的一项。任意一项带 [icon] 或 [description] 时，整组改为左对齐 */
data class SheetAction(
    val title: String,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val icon: IconData? = null,
    val description: String? = null,
    val selected: Boolean = false,
)

/**
 * 底部操作菜单。一般用挂起函数 `overlay.actionSheet(actions)`；需要自己控制显隐时直接用它。
 * @param onResult 选中的下标，取消为 null
 */
@Composable
fun ActionSheet(
    visible: Boolean,
    actions: List<SheetAction>,
    onResult: (Int?) -> Unit,
    title: String? = null,
    cancelText: String = i18n("ui_cancel"),
    onHidden: () -> Unit = {},
) {
    val leftAligned = actions.any { it.icon != null || it.description != null || it.selected }
    val scrollable = actions.size > MAX_STATIC_ITEMS
    AppBottomSheet(
        visible, onDismiss = { onResult(null) }, containerColor = AppColors.pageBg,
        drag = if (scrollable) SheetDrag.HEADER else SheetDrag.ALL, onHidden = onHidden,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space3).padding(bottom = AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
                if (title != null) {
                    Text(
                        title, Modifier.fillMaxWidth().focusWhenOpened().padding(horizontal = AppDimens.space4, vertical = AppDimens.space3), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.4f, color = AppColors.textSecondary, textAlign = if (leftAligned) TextAlign.Start else TextAlign.Center),
                    )
                    AppDivider()
                }
                val row: @Composable (Int) -> Unit = { i ->
                    if (i > 0) AppDivider(Modifier.padding(horizontal = AppDimens.space4))
                    ActionRow(actions[i], leftAligned) { onResult(i) }
                }
                if (scrollable) LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) { items(actions.size) { row(it) } }
                else actions.indices.forEach { row(it) }
            }
            Box(
                Modifier.fillMaxWidth().height(ROW_HEIGHT).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).throttleClick { onResult(null) },
                contentAlignment = Alignment.Center,
            ) {
                Text(cancelText, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun ActionRow(action: SheetAction, leftAligned: Boolean, onClick: () -> Unit) {
    val color = when {
        !action.enabled -> AppColors.disabled
        action.destructive -> AppColors.danger
        action.selected -> AppColors.brand
        else -> AppColors.textPrimary
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).throttleClick(enabled = action.enabled, onClick = onClick).padding(horizontal = AppDimens.space4, vertical = AppDimens.space2),
        horizontalArrangement = if (leftAligned) Arrangement.spacedBy(AppDimens.space3) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (action.icon != null) AppIcon(action.icon, size = AppDimens.iconL, tint = color)
        Column(if (leftAligned) Modifier.weight(1f) else Modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(action.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.subtitle, color = color))
            if (action.description != null) Text(
                action.description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = AppFonts.caption, color = if (action.enabled) AppColors.textSecondary else AppColors.disabled),
            )
        }
        if (action.selected) AppIcon(AppIcons.CHECK, tint = AppColors.brand)
    }
}

private val ROW_HEIGHT = 54.dp
private const val MAX_STATIC_ITEMS = 8
