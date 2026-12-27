package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11yClickable
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.AnimatedVisibility
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.animation.expandHorizontally
import com.tencent.kuikly.compose.animation.fadeIn
import com.tencent.kuikly.compose.animation.fadeOut
import com.tencent.kuikly.compose.animation.shrinkHorizontally
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.defaultMinSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.semantics.contentDescription
import com.tencent.kuikly.compose.ui.semantics.semantics
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 悬浮按钮（社区发帖、回到顶部），放在页面 Box 的右下角。给了 [text] 时是「图标 + 文字」的胶囊，
 * 列表向下滚动时可把 [expanded] 设为 false 收成圆形，避免挡内容。
 * `AppFab(AppIcons.ADD, "发帖", Modifier.align(Alignment.BottomEnd).padding(16.dp), text = "发帖", expanded = !scrolling) { … }`
 */
@Composable
fun AppFab(
    icon: IconData,
    label: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    expanded: Boolean = true,
    color: Color = AppColors.brand,
    contentColor: Color = AppColors.textOnBrand,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        modifier.pressable(scale = 0.94f, interactionSource = source, onClick = onClick)
            .semantics { contentDescription = label }
            .shadow(AppDimens.space2, CircleShape, spotColor = if (color == AppColors.cardBg) Color.Black.copy(alpha = 0.3f) else color.copy(alpha = 0.5f))
            .height(FAB_SIZE).defaultMinSize(minWidth = FAB_SIZE).clip(CircleShape).background(pressedColor(color, pressed))
            .padding(horizontal = (FAB_SIZE - AppDimens.iconL) / 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        AppIcon(icon, size = AppDimens.iconL, tint = contentColor)
        if (text != null) AnimatedVisibility(
            visible = expanded,
            enter = expandHorizontally(tween(AppMotion.NORMAL, easing = AppMotion.enter)) + fadeIn(tween(AppMotion.NORMAL)),
            exit = shrinkHorizontally(tween(AppMotion.NORMAL, easing = AppMotion.standard)) + fadeOut(tween(AppMotion.FAST)),
        ) {
            Text(text, Modifier.padding(start = AppDimens.space2), maxLines = 1, style = textStyle(AppFonts.subtitle, contentColor, FontWeight.Medium))
        }
    }
}

private val FAB_SIZE = 56.dp

/** [ButtonGroup] 的一项，图标和文字至少给一个 */
class ButtonGroupItem(val text: String = "", val icon: IconData? = null, val enabled: Boolean = true)

/**
 * 按钮组：几个同级操作连成一条（撤销 / 重做、上一台 / 下一台）。在选项之间**切换状态**用 [SegmentedControl]。
 * `ButtonGroup(listOf(ButtonGroupItem("复制", AppIcons.COPY), ButtonGroupItem("分享", AppIcons.SHARE))) { index -> … }`
 */
@Composable
fun ButtonGroup(items: List<ButtonGroupItem>, modifier: Modifier = Modifier, onClick: (Int) -> Unit) {
    val shape = RoundedCornerShape(AppDimens.radiusSmall)
    Row(modifier.height(AppDimens.buttonHeightM).clip(shape).background(AppColors.subtleBg).border(1.dp, AppColors.divider, shape)) {
        items.forEachIndexed { i, item ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(AppColors.divider))
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            Row(
                Modifier.fillMaxHeight().alpha(if (item.enabled) 1f else DISABLED_ALPHA)
                    .background(if (pressed) AppColors.track else Color.Transparent)
                    .a11yClickable(item.enabled, Role.Button, source) { onClick(i) }
                    .padding(horizontal = AppDimens.space4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
            ) {
                if (item.icon != null) AppIcon(item.icon, size = AppDimens.iconS, tint = AppColors.textBody)
                if (item.text.isNotEmpty()) Text(item.text, maxLines = 1, style = textStyle(AppFonts.caption, AppColors.textBody, FontWeight.Medium))
            }
        }
    }
}
