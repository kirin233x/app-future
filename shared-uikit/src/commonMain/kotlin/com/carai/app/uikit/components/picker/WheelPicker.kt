package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.CubicBezierEasing
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.Orientation
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.gestures.draggable
import com.tencent.kuikly.compose.foundation.gestures.rememberDraggableState
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.RowScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 滚轮（所有选择器的基础）。松手后带惯性减速并停在整格；点某一项会滚过去；中间放大、上下渐隐。
 * 选中项在**松手瞬间**就回调，不等滚动停下，所以边滚边点「确定」也不会拿到旧值。
 * ```
 * WheelPicker(hours, index, { index = it }, Modifier.weight(1f), loop = true)
 * ```
 * 多列并排时用 [WheelRow] 包住，选中高亮带会贯穿所有列。
 * @param loop 首尾相接（时、分）；选项少于 [visibleCount] 时自动不循环
 */
@Composable
fun WheelPicker(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visibleCount: Int = 5,
    itemHeight: Dp = WHEEL_ITEM,
    loop: Boolean = false,
    highlight: Boolean = true,
) {
    val count = items.size
    val cyclic = loop && count > visibleCount
    val scope = rememberCoroutineScope()
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    // 选项范围变了但选中的还是同一项（换年份后日列从 23–31 变成 1–31）：直接换位置，不滚动
    val label = items.getOrNull(selectedIndex)
    val anchor = remember { object { var label = label; var count = count; var version = 0 } }
    if (anchor.count != count && anchor.label == label) anchor.version++
    anchor.label = label
    anchor.count = count
    val pos = remember(anchor.version) { Animatable(selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0)).toFloat()) }
    // 正要停到的位置。循环模式下 pos 不取模，所以可能超出 0..count
    val target = remember(pos) { intArrayOf(pos.value.roundToInt()) }
    val report by rememberUpdatedState(onSelected)
    val size by rememberUpdatedState(count)
    val isCyclic by rememberUpdatedState(cyclic)
    val center by remember(pos) { derivedStateOf { pos.value.roundToInt() } }

    fun settle(to: Float, duration: Int) {
        if (size == 0) return
        val i = to.roundToInt().let { if (isCyclic) it else it.coerceIn(0, size - 1) }
        target[0] = i
        scope.launch { pos.animateTo(i.toFloat(), tween(duration, easing = WheelEasing)) }
        report(i.mod(size))
    }

    // 外部改了选中项，或选项变少（2 月没有 30 日）→ 滚到新位置
    LaunchedEffect(selectedIndex, count, cyclic, pos) {
        if (count == 0) return@LaunchedEffect
        val want = selectedIndex.coerceIn(0, count - 1)
        val now = target[0]
        if (now.mod(count) != want || (!cyclic && now !in 0 until count)) {
            val to = if (cyclic) now + ((want - now.mod(count) + count + count / 2).mod(count) - count / 2) else want
            target[0] = to
            pos.animateTo(to.toFloat(), tween(AppMotion.NORMAL, easing = AppMotion.standard))
        }
        if (want != selectedIndex) report(want)
    }

    val drag = rememberDraggableState { delta ->
        val outside = !isCyclic && (pos.value < 0f || pos.value > size - 1f)
        scope.launch { pos.snapTo(pos.value - delta / itemPx * if (outside) 0.35f else 1f) }
    }
    Box(
        modifier.fillMaxWidth().height(itemHeight * visibleCount).clipToBounds()
            .pointerInput(itemPx, pos) {
                detectTapGestures { p ->
                    val d = ((p.y - this.size.height / 2f) / itemPx).roundToInt()
                    settle(pos.value.roundToInt() + d.toFloat(), AppMotion.NORMAL)
                }
            }
            .draggable(
                drag, Orientation.Vertical,
                onDragStopped = { velocity ->
                    val travel = -velocity / itemPx * 0.22f
                    settle(pos.value + travel, (240 + abs(travel) * 60).toInt().coerceAtMost(1100))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (highlight) WheelBand(itemHeight)
        val half = visibleCount / 2 + 1
        for (i in center - half..center + half) {
            if (count == 0 || (!cyclic && i !in 0 until count)) continue
            key(i) {
                Box(
                    Modifier.fillMaxWidth().height(itemHeight).graphicsLayer {
                        val d = i - pos.value
                        val far = abs(d)
                        translationY = d * itemPx * (1f - 0.03f * far)
                        scaleX = 1f - 0.07f * far
                        scaleY = 1f - 0.07f * far
                        alpha = (1f - far * 0.32f).coerceIn(0f, 1f)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        items[i.mod(count)], Modifier.padding(horizontal = AppDimens.space1), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = textStyle(AppFonts.subtitle, AppColors.textPrimary, if (i == center) FontWeight.Medium else FontWeight.Normal, TextAlign.Center),
                    )
                }
            }
        }
    }
}

@Composable
private fun WheelBand(height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg))
}

/** 多列滚轮的容器：画一条贯穿的高亮带。里面的 [WheelPicker] 传 `highlight = false`，用 `Modifier.weight()` 分宽度 */
@Composable
fun WheelRow(modifier: Modifier = Modifier, itemHeight: Dp = WHEEL_ITEM, content: @Composable RowScope.() -> Unit) {
    Box(modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding, vertical = AppDimens.space2), contentAlignment = Alignment.Center) {
        WheelBand(itemHeight)
        Row(Modifier.fillMaxWidth(), content = content)
    }
}

internal val WHEEL_ITEM = 44.dp
private val WheelEasing = CubicBezierEasing(0.12f, 0.8f, 0.2f, 1f)
