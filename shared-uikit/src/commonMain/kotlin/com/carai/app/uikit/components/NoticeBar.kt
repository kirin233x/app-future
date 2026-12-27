package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.LinearEasing
import com.tencent.kuikly.compose.animation.core.animate
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * 跑马灯：内容放得下就静止，放不下才循环滚动。适合单行文字，[content] 里不要用 fillMaxWidth。
 * @param speed 每秒滚动的距离
 * ```
 * Marquee { Text(longText, maxLines = 1) }
 * ```
 */
@Composable
fun Marquee(modifier: Modifier = Modifier, speed: Dp = 36.dp, gap: Dp = 40.dp, startDelayMs: Int = 1200, content: @Composable () -> Unit) {
    var boxWidth by remember { mutableIntStateOf(0) }
    var contentWidth by remember { mutableIntStateOf(0) }
    var shift by remember { mutableFloatStateOf(0f) }
    val overflow = contentWidth > boxWidth && boxWidth > 0
    val density = LocalDensity.current
    val distance = contentWidth + with(density) { gap.toPx() }
    LaunchedEffect(overflow, distance) {
        shift = 0f
        if (!overflow) return@LaunchedEffect
        val duration = (distance / with(density) { speed.toPx() } * 1000).toInt().coerceAtLeast(1)
        while (true) {
            delay(startDelayMs.toLong())
            animate(0f, distance, animationSpec = tween(duration, easing = LinearEasing)) { v, _ -> shift = v }
            shift = 0f
        }
    }
    // 溢出时放两份首尾相接，第一份滚出去时第二份正好到起点
    Layout(
        content = { Box { content() }; if (overflow) Box { content() } },
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val first = placeables[0]
        contentWidth = first.width
        val width = if (constraints.hasBoundedWidth) first.width.coerceIn(constraints.minWidth, constraints.maxWidth) else first.width
        boxWidth = width
        layout(width, first.height) {
            placeables.forEachIndexed { i, p -> p.place((i * distance - shift).roundToInt(), 0) }
        }
    }
}

/**
 * 通知栏（活动公告、车辆提醒）：可点击、可关闭；文字放不下时自动横向滚动。
 * @param scroll false = 不滚动，最多两行（大字号下也要看全的操作提示用它）
 */
@Composable
fun NoticeBar(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AppColors.warning,
    icon: IconData = AppIcons.BELL,
    scroll: Boolean = true,
    onClick: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    NoticeFrame(modifier, color, icon, onClick, onClose, wrap = !scroll) {
        if (scroll) Marquee(Modifier.fillMaxWidth()) { Text(text, color = color, fontSize = AppFonts.caption, maxLines = 1) }
        else Text(text, color = color, fontSize = AppFonts.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 多条公告上下轮播。只有一条时不滚动。
 * @param onClick 参数为当前这条的下标
 */
@Composable
fun NoticeCarousel(
    items: List<String>,
    modifier: Modifier = Modifier,
    color: Color = AppColors.warning,
    icon: IconData = AppIcons.BELL,
    intervalMs: Long = 3000,
    onClick: ((index: Int) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    var index by remember(items) { mutableIntStateOf(0) }
    val turn = remember(items) { Animatable(0f) }
    LaunchedEffect(items) {
        while (items.size > 1) {
            delay(intervalMs)
            turn.animateTo(1f, tween(AppMotion.SLOW, easing = AppMotion.standard))
            index = (index + 1) % items.size
            turn.snapTo(0f)
        }
    }
    NoticeFrame(modifier, color, icon, onClick?.let { { it(index) } }, null) {
        Box(Modifier.fillMaxWidth().height(NoticeLine).clipToBounds()) {
            for (step in 0..minOf(1, items.size - 1)) {
                Box(Modifier.fillMaxWidth().height(NoticeLine).offset { IntOffset(0, ((step - turn.value) * NoticeLine.toPx()).roundToInt()) }, contentAlignment = Alignment.CenterStart) {
                    Text(items[(index + step) % items.size], color = color, fontSize = AppFonts.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val NoticeLine = 20.dp

@Composable
private fun NoticeFrame(modifier: Modifier, color: Color, icon: IconData, onClick: (() -> Unit)?, onClose: (() -> Unit)?, wrap: Boolean = false, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().then(if (wrap) Modifier.heightIn(min = 36.dp) else Modifier.height(36.dp)).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(color.copy(alpha = if (AppColors.isDark) 0.18f else 0.1f))
            .let { if (onClick != null) it.throttleClick(onClick = onClick) else it }.padding(start = AppDimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, Modifier.padding(end = AppDimens.space2), size = AppDimens.iconS, tint = color)
        Box(Modifier.weight(1f).padding(vertical = if (wrap) AppDimens.space2 else 0.dp), contentAlignment = Alignment.CenterStart) { content() }
        when {
            onClose != null -> Box(Modifier.a11y(i18n("ui_close")).throttleClick(onClick = onClose).height(36.dp).padding(horizontal = AppDimens.space3), contentAlignment = Alignment.Center) { AppIcon(AppIcons.CLOSE, size = 14.dp, tint = color) }
            onClick != null -> AppIcon(AppIcons.ARROW_RIGHT, Modifier.padding(start = AppDimens.space2, end = AppDimens.space3), size = 14.dp, tint = color)
            else -> Spacer(Modifier.width(AppDimens.space3))
        }
    }
}
