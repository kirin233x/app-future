package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectHorizontalDragGestures
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 滑块。点轨道直接跳到该位置，横向拖动连续调节（竖向滑动仍然滚动页面）。
 * ```
 * AppSlider(volume, { volume = it }, range = 0f..100f, valueLabel = { "${it.roundToInt()}%" })
 * AppSlider(level, { level = it }, range = 0f..3f, steps = 2, marks = listOf("关", "低", "中", "高"))
 * ```
 * @param steps 起点和终点之间的档位数，> 0 时吸附到档位并显示刻度
 * @param valueLabel 拖动时在滑块上方显示的气泡文字
 * @param marks 轨道下方等距的文字，第一个对应起点、最后一个对应终点
 */
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    valueLabel: ((Float) -> String)? = null,
    marks: List<String>? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    SliderCore(listOf(value), { _, v -> onValueChange(v) }, modifier, range, steps, enabled, valueLabel, marks, onValueChangeFinished)
}

/**
 * 区间滑块（价格、续航筛选）。两端不会互相越过。
 * `RangeSlider(price, { price = it }, range = 0f..50f, valueLabel = { "${it.roundToInt()} 万" })`
 */
@Composable
fun RangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    valueLabel: ((Float) -> String)? = null,
    marks: List<String>? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    SliderCore(
        listOf(value.start, value.endInclusive),
        { i, v -> onValueChange(if (i == 0) v.coerceAtMost(value.endInclusive)..value.endInclusive else value.start..v.coerceAtLeast(value.start)) },
        modifier, range, steps, enabled, valueLabel, marks, onValueChangeFinished,
    )
}

@Composable
private fun SliderCore(
    values: List<Float>,
    onValue: (Int, Float) -> Unit,
    modifier: Modifier,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    valueLabel: ((Float) -> String)?,
    marks: List<String>?,
    onFinished: (() -> Unit)?,
) {
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fractions = values.map { ((it - range.start) / span).coerceIn(0f, 1f) }
    var active by remember { mutableStateOf(-1) }
    // 手势协程只启动一次，通过 State 读最新的值和回调
    val latest by rememberUpdatedState(fractions)
    val report by rememberUpdatedState(onValue)
    val finish by rememberUpdatedState(onFinished)
    fun toValue(f: Float): Float {
        val snapped = if (steps > 0) (f * (steps + 1)).roundToInt() / (steps + 1f) else f
        return range.start + span * snapped.coerceIn(0f, 1f)
    }

    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA)) {
        val radius = with(LocalDensity.current) { (THUMB / 2).toPx() }
        fun fractionAt(x: Float, width: Int) = ((x - radius) / (width - 2 * radius)).coerceIn(0f, 1f)
        fun nearest(f: Float): Int = when {
            latest.size == 1 -> 0
            // 两个滑块重叠时，往哪边拖就拿哪一个
            latest[0] == latest[1] -> if (f < latest[0]) 0 else 1
            else -> if (abs(f - latest[0]) <= abs(f - latest[1])) 0 else 1
        }
        val gestures = if (!enabled) Modifier else Modifier
            .pointerInput(range, steps) {
                detectTapGestures { p -> fractionAt(p.x, size.width).let { report(nearest(it), toValue(it)) }; finish?.invoke() }
            }
            .pointerInput(range, steps) {
                detectHorizontalDragGestures(
                    onDragStart = { active = nearest(fractionAt(it.x, size.width)) },
                    onDragEnd = { active = -1; finish?.invoke() },
                    onDragCancel = { active = -1; finish?.invoke() },
                ) { change, _ ->
                    change.consume()
                    report(active.coerceAtLeast(0), toValue(fractionAt(change.position.x, size.width)))
                }
            }
        SliderTrack(fractions, if (steps > 0) steps + 2 else 0, active, valueLabel?.let { label -> values.map(label) }, gestures)
        if (marks != null) SliderMarks(marks, fractions.singleOrNull())
    }
}

/** 轨道、已选段、刻度、滑块、气泡放在同一个 Layout 里，位置一次算好，拖动时不会错帧 */
@Composable
private fun SliderTrack(fractions: List<Float>, ticks: Int, active: Int, labels: List<String>?, modifier: Modifier) {
    val brand = AppColors.brand
    val from = if (fractions.size > 1) fractions[0] else 0f
    val to = fractions.last()
    Layout(
        content = {
            Box(Modifier.clip(CircleShape).background(AppColors.track))
            Box(Modifier.clip(CircleShape).background(brand))
            repeat(ticks) { i ->
                val f = i / (ticks - 1f)
                val inside = f in from..to
                Box(Modifier.size(TICK).clip(CircleShape).background(if (inside) AppColors.textOnBrand.copy(alpha = 0.7f) else AppColors.textHint))
            }
            fractions.forEachIndexed { i, _ ->
                val scale by animateFloatAsState(if (i == active) 1.15f else 1f, tween(AppMotion.FAST))
                Box(Modifier.size(THUMB).graphicsLayer { scaleX = scale; scaleY = scale }.shadow(3.dp, CircleShape).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(brand))
                }
            }
            labels?.forEachIndexed { i, text ->
                val a by animateFloatAsState(if (i == active) 1f else 0f, tween(AppMotion.FAST))
                Box(Modifier.alpha(a).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(brand).padding(horizontal = AppDimens.space2, vertical = AppDimens.space1)) {
                    Text(text, maxLines = 1, style = textStyle(AppFonts.caption, AppColors.textOnBrand, FontWeight.Medium))
                }
            }
        },
        // 有气泡时上方预留位置：卡片会裁剪内容，气泡不能画到外面
        modifier = modifier.fillMaxWidth().height(if (labels != null) TRACK_HEIGHT + LABEL_SPACE else TRACK_HEIGHT),
    ) { m, c ->
        val w = c.maxWidth
        val h = TRACK_HEIGHT.roundToPx()
        val top = c.maxHeight - h
        val thumb = THUMB.roundToPx()
        val line = 4.dp.roundToPx()
        val usable = w - thumb
        fun center(f: Float) = thumb / 2 + (usable * f).roundToInt()
        val left = if (fractions.size > 1) center(from) else 0
        val track = m[0].measure(Constraints.fixed(w, line))
        val fill = m[1].measure(Constraints.fixed((center(to) - left).coerceAtLeast(0), line))
        val rest = m.drop(2).map { it.measure(Constraints()) }
        layout(w, c.maxHeight) {
            val y = top + (h - line) / 2
            track.place(0, y)
            fill.place(left, y)
            for (i in 0 until ticks) rest[i].let { it.place(center(i / (ticks - 1f)) - it.width / 2, top + (h - it.height) / 2) }
            fractions.forEachIndexed { i, f -> rest[ticks + i].let { it.place(center(f) - it.width / 2, top + (h - it.height) / 2) } }
            for (i in ticks + fractions.size until rest.size) {
                val p = rest[i]
                p.place(center(fractions[i - ticks - fractions.size]) - p.width / 2, top + (h - thumb) / 2 - p.height - 6.dp.roundToPx())
            }
        }
    }
}

@Composable
private fun SliderMarks(marks: List<String>, fraction: Float?) {
    val current = fraction?.let { (it * (marks.size - 1)).roundToInt() } ?: -1
    Layout(
        content = { marks.forEachIndexed { i, t -> Text(t, maxLines = 1, style = textStyle(AppFonts.tiny, if (i == current) AppColors.brand else AppColors.textSecondary)) } },
        modifier = Modifier.fillMaxWidth(),
    ) { m, c ->
        val p = m.map { it.measure(Constraints()) }
        val thumb = THUMB.roundToPx()
        layout(c.maxWidth, p.maxOf { it.height }) {
            p.forEachIndexed { i, it ->
                val x = thumb / 2 + (c.maxWidth - thumb) * i / (p.size - 1).coerceAtLeast(1) - it.width / 2
                it.place(x.coerceIn(0, (c.maxWidth - it.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

private val TRACK_HEIGHT = 36.dp
private val LABEL_SPACE = 24.dp
private val THUMB = 22.dp
private val TICK = 4.dp
