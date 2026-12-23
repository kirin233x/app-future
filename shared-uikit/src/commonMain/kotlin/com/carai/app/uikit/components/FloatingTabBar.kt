package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.spring
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 悬浮胶囊的尺寸（展开 / 收起） */
internal object FloatingBar {
    val height = 62.dp
    val collapsedHeight = 50.dp
    val margin = 16.dp
    val collapsedMargin = 48.dp
    val maxWidth = 480.dp
    val pad = 5.dp
    val glowWidth = 112.dp
    val glowHeight = 64.dp
}

private val Pill = RoundedCornerShape(50)

/**
 * 沉浸光感 TabBar 的胶囊本体。所有动画只在 measure / layer 阶段读状态，切换与收起都不触发整条重组。
 * 子节点顺序固定：玻璃底、光效、滑块、各项。
 */
@Composable
internal fun FloatingTabBar(
    items: List<TabItem>,
    selectedKey: String,
    modifier: Modifier,
    state: TabBarState?,
    backdrop: GlassBackdrop?,
    blur: Boolean,
    onSelect: (TabItem) -> Unit,
) {
    val index = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    // 头尾两条弹簧速度不同：移动时滑块先拉长再收拢，像一滴光
    val head = animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.78f, stiffness = 700f))
    val tail = animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.72f, stiffness = 260f))
    val fold = animateFloatAsState(if (state?.collapsed == true) 1f else 0f, spring(dampingRatio = 0.86f, stiffness = 380f))
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(index) {
        pulse.snapTo(1f)
        pulse.animateTo(0f, tween(700, easing = AppMotion.enter))
    }
    val dark = AppColors.isDark
    val brand = AppColors.brand

    Layout(
        content = {
            GlassBackground(Modifier.fillMaxSize(), cornerRadius = FloatingBar.height / 2, backdrop = backdrop, blur = blur)
            GlowTrack(items.size, tail, pulse.asState(), brand, dark)
            Box(
                Modifier.background(Brush.verticalGradient(listOf(brand.copy(alpha = if (dark) 0.30f else 0.15f), brand.copy(alpha = if (dark) 0.14f else 0.07f))), Pill)
                    .border(0.5.dp, if (dark) Color(0x2EFFFFFF) else Color(0x99FFFFFF), Pill),
            )
            items.forEachIndexed { i, item -> FloatingTabItem(item, i == index, fold, onSelect) }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val f = fold.value
        val margin = mix(FloatingBar.margin.toPx(), FloatingBar.collapsedMargin.toPx(), f)
        val w = min(constraints.maxWidth - 2 * margin, FloatingBar.maxWidth.toPx()).roundToInt()
        val h = mix(FloatingBar.height.toPx(), FloatingBar.collapsedHeight.toPx(), f).roundToInt()
        val pad = FloatingBar.pad.toPx()
        val itemW = (w - 2 * pad) / items.size
        // 弹簧回弹会越过首尾项，夹住才不会伸出胶囊
        val last = items.size - 1f
        val from = min(head.value, tail.value).coerceIn(0f, last)
        val to = max(head.value, tail.value).coerceIn(0f, last)
        val glass = measurables[0].measure(Constraints.fixed(w, h))
        val glow = measurables[1].measure(Constraints.fixed(w, h))
        val slider = measurables[2].measure(Constraints.fixed((itemW * (to - from + 1)).roundToInt(), (h - 2 * pad).roundToInt()))
        val tabs = List(items.size) { measurables[3 + it].measure(Constraints.fixed(itemW.roundToInt(), h)) }
        val left = (constraints.maxWidth - w) / 2
        layout(constraints.maxWidth, h) {
            glass.place(left, 0)
            glow.place(left, 0)
            slider.place((left + pad + itemW * from).roundToInt(), pad.roundToInt())
            tabs.forEachIndexed { i, p -> p.place((left + pad + itemW * i).roundToInt(), 0) }
        }
    }
}

/** 跟着滑块走的两束光：底边往上透的光晕 + 顶边一线流光。裁在胶囊内；切换瞬间更亮 */
@Composable
private fun GlowTrack(count: Int, position: State<Float>, pulse: State<Float>, color: Color, dark: Boolean) {
    Layout(
        content = {
            SoftGlow(color, Modifier.graphicsLayer { alpha = 0.65f + 0.35f * pulse.value }, strength = if (dark) 0.75f else 0.5f)
            Box(Modifier.background(Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = if (dark) 0.9f else 0.55f), color.copy(alpha = 0f)))))
        },
        modifier = Modifier.clip(Pill),
    ) { measurables, constraints ->
        val gw = FloatingBar.glowWidth.roundToPx()
        val gh = FloatingBar.glowHeight.roundToPx()
        val glow = measurables[0].measure(Constraints.fixed(gw, gh))
        val pad = FloatingBar.pad.toPx()
        val itemW = (constraints.maxWidth - 2 * pad) / count
        val sheen = measurables[1].measure(Constraints.fixed(itemW.roundToInt(), 1.dp.roundToPx()))
        layout(constraints.maxWidth, constraints.maxHeight) {
            sheen.place((pad + itemW * position.value).roundToInt(), 0)
            glow.place((pad + itemW * (position.value + 0.5f) - gw / 2f).roundToInt(), constraints.maxHeight - gh * 5 / 9)
        }
    }
}

@Composable
private fun FloatingTabItem(item: TabItem, selected: Boolean, fold: State<Float>, onSelect: (TabItem) -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    // 阻尼低一点，选中时图标轻微放大并回弹
    val pick = animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 420f))
    val press = animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.7f, stiffness = 900f))
    val idle = AppColors.textPrimary.copy(alpha = 0.62f)
    val textColor by animateColorAsState(if (selected) AppColors.brand else idle, tween(AppMotion.FAST))
    Box(
        Modifier.clickable(interactionSource = touch, indication = null) { onSelect(item) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                translationY = mix(-8.dp.toPx(), 0f, fold.value)
                val s = press.value * (1f + 0.1f * pick.value)
                scaleX = s
                scaleY = s
            },
        ) {
            if (item.iconContent != null) item.iconContent.invoke(selected)
            else Box(Modifier.size(AppDimens.iconL)) {
                AppIcon(item.icon, Modifier.graphicsLayer { alpha = (1f - pick.value).coerceIn(0f, 1f) }, size = AppDimens.iconL, tint = idle)
                AppIcon(item.icon, Modifier.graphicsLayer { alpha = pick.value.coerceIn(0f, 1f) }, size = AppDimens.iconL, tint = AppColors.brand, filled = true)
            }
            item.badge?.let { TabBadge(it) }
        }
        Text(
            item.title,
            Modifier.graphicsLayer {
                translationY = 14.dp.toPx()
                alpha = (1f - fold.value * 1.8f).coerceIn(0f, 1f)
            },
            maxLines = 1,
            softWrap = false,
            // 选中与否用同一字重：切换时文字宽度不变，不会抖
            style = TextStyle(fontSize = AppFonts.tiny, color = textColor, fontWeight = FontWeight.Medium),
        )
    }
}

/** 角标挂在图标右上角：红点贴边，数字从图标右侧向外长，不遮住图标 */
@Composable
internal fun TabBadge(badge: String) {
    Badge(badge, if (badge.isEmpty()) Modifier.offset(x = 19.dp, y = (-1).dp) else Modifier.offset(x = 14.dp, y = (-5).dp))
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
