package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.a11yClickable
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.requiredSize
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.SolidColor
import com.tencent.kuikly.compose.ui.graphics.TransformOrigin
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 悬浮胶囊的尺寸 */
internal object FloatingBar {
    val height = 62.dp
    val margin = 16.dp
    val maxWidth = 480.dp
    val pad = 5.dp
    val glowWidth = 112.dp
    val glowHeight = 64.dp
    /** 胶囊和右侧圆钮的间隔 */
    val actionGap = 10.dp
    /** 收起时整条等比缩小 */
    const val COLLAPSED_SCALE = 0.8f
}

private val Pill = RoundedCornerShape(50)

/**
 * 沉浸光感 TabBar 的胶囊本体。
 * 切换、收起只改图层的位移 / 缩放 / 透明度，由系统执行（[rememberNativeMotion]）：滑动列表时共享层在忙着创建卡片，
 * 如果动画也逐帧经过共享层就会一顿一顿。所以这里不要改成会引起重新测量或重绘 Canvas 的动画。
 */
@Composable
internal fun FloatingTabBar(
    items: List<TabItem>,
    selectedKey: String,
    modifier: Modifier,
    state: TabBarState?,
    backdrop: GlassBackdrop?,
    blur: Boolean,
    action: TabAction?,
    onSelect: (TabItem) -> Unit,
) {
    val index = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val folded = state?.collapsed == true
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        // 胶囊和圆钮一起缩放，收起时间隔才不会变
        Row(
            Modifier.padding(horizontal = FloatingBar.margin).widthIn(max = FloatingBar.maxWidth).fillMaxWidth().height(FloatingBar.height)
                .then(rememberNativeMotion(folded)).graphicsLayer {
                    val s = if (folded) FloatingBar.COLLAPSED_SCALE else 1f
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
            horizontalArrangement = Arrangement.spacedBy(FloatingBar.actionGap),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                GlassBackground(Modifier.matchParentSize(), cornerRadius = FloatingBar.height / 2, backdrop = backdrop, blur = blur)
                Box(Modifier.matchParentSize().clip(Pill)) { TabIndicator(items.size, index) }
                Row(Modifier.fillMaxSize().padding(horizontal = FloatingBar.pad)) {
                    items.forEachIndexed { i, item -> FloatingTabItem(item, i == index, folded, Modifier.weight(1f).fillMaxHeight(), onSelect) }
                }
            }
            if (action != null) TabActionButton(action, FloatingBar.height) {
                GlassBackground(Modifier.fillMaxSize(), cornerRadius = FloatingBar.height / 2, backdrop = backdrop, blur = blur)
            }
        }
    }
}

/** [TabAction] 的圆钮，底部和侧边导航共用，[background] 画各自的底 */
@Composable
internal fun TabActionButton(action: TabAction, size: Dp, background: @Composable () -> Unit) {
    Box(
        action.modifier.size(size).a11y(action.label).pressable(scale = 0.92f) {
            Kit.core.system.vibrate(HapticType.LIGHT)
            action.onClick()
        },
        contentAlignment = Alignment.Center,
    ) {
        background()
        Box {
            AppIcon(action.icon, size = AppDimens.iconL, tint = AppColors.brand, filled = true)
            action.badge?.let { TabBadge(it) }
        }
    }
}

/** 选中项的滑块与两束光（底边往上透的光晕、顶边一线流光），作为一个整体平移；外层把它裁在胶囊内。黑白外观只留滑块 */
@Composable
private fun TabIndicator(count: Int, index: Int) {
    val dark = AppColors.isDark
    val brand = AppColors.brand
    val glow = !AppColors.current.monochrome
    Box(
        Modifier.padding(horizontal = FloatingBar.pad).fillMaxWidth(1f / count).fillMaxHeight()
            .then(rememberNativeMotion(index, SlideCurve)).graphicsLayer { translationX = size.width * index },
    ) {
        if (glow) SoftGlow(
            brand,
            Modifier.align(Alignment.BottomCenter).offset(y = FloatingBar.glowHeight * 4 / 9).requiredSize(FloatingBar.glowWidth, FloatingBar.glowHeight),
            strength = if (dark) 0.6f else 0.4f,
        )
        if (glow) Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(brand.copy(alpha = 0f), brand.copy(alpha = if (dark) 0.9f else 0.55f), brand.copy(alpha = 0f)))))
        Box(
            Modifier.fillMaxSize().padding(vertical = FloatingBar.pad)
                .background(tabSliderBrush(), Pill)
                .border(0.5.dp, if (dark) Color(0x2EFFFFFF) else Color(0x99FFFFFF), Pill),
        )
    }
}

/** 选中滑块的底：彩色主题上深下浅，黑白外观用均匀的浅灰。底部胶囊和侧边导航共用 */
@Composable
internal fun tabSliderBrush(): Brush {
    val brand = AppColors.brand
    val dark = AppColors.isDark
    return if (AppColors.current.monochrome) SolidColor(brand.copy(alpha = if (dark) 0.16f else 0.08f))
    else Brush.verticalGradient(listOf(brand.copy(alpha = if (dark) 0.30f else 0.15f), brand.copy(alpha = if (dark) 0.14f else 0.07f)))
}

private val SlideCurve = MotionCurve(380, 0.3f, 1.15f, 0.4f, 1f)

@Composable
private fun FloatingTabItem(item: TabItem, selected: Boolean, folded: Boolean, modifier: Modifier, onSelect: (TabItem) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val isPressed by touch.collectIsPressedAsState()
    // 先取成普通值，见 rememberNativeMotion 的说明
    val pressed = isPressed
    val idle = AppColors.textPrimary.copy(alpha = 0.62f)
    Box(modifier.a11y(selected = selected).a11yClickable(true, Role.Button, touch) { onSelect(item) }, contentAlignment = Alignment.Center) {
        Box(rememberNativeMotion(folded).graphicsLayer { translationY = if (folded) 0f else -8.dp.toPx() }) {
            // 选中时图标放大一点并回弹，按下时缩小
            Box(
                rememberNativeMotion(selected to pressed, MotionCurve.Bouncy).graphicsLayer {
                    val s = (if (pressed) 0.88f else 1f) * (if (selected) 1.1f else 1f)
                    scaleX = s
                    scaleY = s
                },
            ) {
                if (item.iconContent != null) item.iconContent.invoke(selected)
                else {
                    // 透明度放在外层：直接加在图标上会让矢量路径跟着重画
                    Box(rememberNativeMotion(selected).graphicsLayer { alpha = if (selected) MIN_ALPHA else 1f }) { AppIcon(item.icon, size = AppDimens.iconL, tint = idle) }
                    Box(rememberNativeMotion(selected).graphicsLayer { alpha = if (selected) 1f else MIN_ALPHA }) { AppIcon(item.icon, size = AppDimens.iconL, tint = AppColors.brand, filled = true) }
                }
            }
            item.badge?.let { TabBadge(it) }
        }
        Text(
            item.title,
            rememberNativeMotion(folded, MotionCurve.Quick).graphicsLayer {
                translationY = 14.dp.toPx()
                alpha = if (folded) MIN_ALPHA else 1f
            },
            maxLines = 1,
            softWrap = false,
            // 选中与否用同一字重：切换时文字宽度不变，不会抖
            style = TextStyle(fontSize = AppFonts.tiny, color = if (selected) AppColors.brand else idle, fontWeight = FontWeight.Medium),
        )
    }
}

/** 角标挂在图标右上角：红点贴边，数字从图标右侧向外长，不遮住图标 */
@Composable
internal fun TabBadge(badge: String) {
    Badge(badge, if (badge.isEmpty()) Modifier.offset(x = 19.dp, y = (-1).dp) else Modifier.offset(x = 14.dp, y = (-5).dp))
}
