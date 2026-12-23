package com.carai.app.uikit.components

import com.carai.app.core.window.Posture
import com.carai.app.uikit.window.LocalWindowInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.carai.app.core.util.GridMath
import com.carai.app.core.util.Responsive
import com.carai.app.core.util.WidthClass
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.layout.Measurable
import com.tencent.kuikly.compose.ui.layout.MeasureResult
import com.tencent.kuikly.compose.ui.layout.MeasureScope
import com.tencent.kuikly.compose.ui.layout.layoutId
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val GridColumns = 12

private data class GridSpan(val compact: Int, val medium: Int, val expanded: Int)

/** [GridRow] 的内容作用域 */
object GridRowScope {
    /** 占 12 栅格里的几格：手机 / 折叠屏展开 / 平板。不写时占整行 */
    fun Modifier.span(compact: Int, medium: Int = compact, expanded: Int = medium): Modifier = layoutId(GridSpan(compact, medium, expanded))
}

/**
 * 12 栅格布局，按容器宽度（<600 / <840 / 更宽）决定每项占几格，放不下自动换行，兼顾折叠屏和平板。
 * ```
 * GridRow { cards.forEach { CardView(it, Modifier.span(12, 6, 4)) } }
 * ```
 */
@Composable
fun GridRow(modifier: Modifier = Modifier, gap: Dp = AppDimens.gap, rowGap: Dp = gap, content: @Composable GridRowScope.() -> Unit) {
    Layout(content = { GridRowScope.content() }, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val width = constraints.maxWidth
        val g = gap.roundToPx()
        val cls = WidthClass.of(width.toDp().value)
        val spans = measurables.map { m -> (m.layoutId as? GridSpan)?.let { Responsive(it.compact, it.medium, it.expanded).at(cls) }?.coerceIn(1, GridColumns) ?: GridColumns }
        val unit = (width - g * (GridColumns - 1)).toFloat() / GridColumns
        placeRows(GridMath.packRows(spans, GridColumns), measurables, width, g, rowGap.roundToPx()) { (unit * spans[it] + g * (spans[it] - 1)).toInt() }
    }
}

/**
 * 等宽自适应网格：每项至少 [minItemWidth] 宽，能放几列放几列（手机 2 列、平板自动变 4 列）。
 * 不是懒加载，适合 ≤ 30 项。
 */
@Composable
fun AdaptiveGrid(minItemWidth: Dp, modifier: Modifier = Modifier, maxColumns: Int = 6, gap: Dp = AppDimens.gap, rowGap: Dp = gap, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val width = constraints.maxWidth
        val g = gap.roundToPx()
        val columns = GridMath.columnsFor(width.toFloat(), minItemWidth.toPx(), g.toFloat(), maxColumns)
        val item = (width - g * (columns - 1)) / columns
        placeRows(measurables.indices.chunked(columns), measurables, width, g, rowGap.roundToPx()) { item }
    }
}

/** 同一行等高：按行内最高的一项拉齐，卡片底边对齐 */
private fun MeasureScope.placeRows(rows: List<List<Int>>, measurables: List<Measurable>, width: Int, gap: Int, rowGap: Int, itemWidth: (Int) -> Int): MeasureResult {
    val placed = rows.map { row ->
        val h = row.maxOf { measurables[it].maxIntrinsicHeight(itemWidth(it)) }
        row.map { measurables[it].measure(Constraints(itemWidth(it), itemWidth(it), h, h)) }
    }
    val height = placed.sumOf { r -> r.maxOf { it.height } } + rowGap * (placed.size - 1).coerceAtLeast(0)
    return layout(width, height) {
        var y = 0
        placed.forEach { row ->
            var x = 0
            row.forEach { it.place(x, y); x += it.width + gap }
            y += row.maxOf { it.height } + rowGap
        }
    }
}

/**
 * 瀑布流（内容少、嵌在页面里）：每项放进当前最短的一列。列表很长或要分页时用 [PagingStaggeredGrid]。
 */
@Composable
fun WaterFlow(modifier: Modifier = Modifier, columns: Int = 2, gap: Dp = AppDimens.space2, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val g = gap.roundToPx()
        val item = (constraints.maxWidth - g * (columns - 1)) / columns
        val bottoms = IntArray(columns)
        val spots = measurables.map { m ->
            val p = m.measure(Constraints(minWidth = item, maxWidth = item))
            val c = bottoms.indices.minByOrNull { bottoms[it] } ?: 0
            val y = bottoms[c]
            bottoms[c] += p.height + g
            Triple(p, c * (item + g), y)
        }
        layout(constraints.maxWidth, ((bottoms.maxOrNull() ?: 0) - g).coerceAtLeast(0)) { spots.forEach { (p, x, y) -> p.place(x, y) } }
    }
}

/**
 * 分栏：宽屏左右两栏同时显示，窄屏只显示一栏，[showDetail] 切换时左右滑动过渡（邮件、设置、订单）。
 * 半折叠（书本姿态）时自动沿折痕分栏，两栏都不跨折痕。
 * @param ratio 宽屏时左栏占比
 * @param twoPaneMinWidth 达到这个宽度才分两栏
 */
@Composable
fun SplitLayout(
    showDetail: Boolean,
    modifier: Modifier = Modifier,
    ratio: Float = 0.38f,
    twoPaneMinWidth: Dp = WidthClass.MEDIUM.minWidthDp.dp,
    list: @Composable () -> Unit,
    detail: @Composable () -> Unit,
) {
    val window = LocalWindowInfo.current
    val slide by animateFloatAsState(if (showDetail) 1f else 0f, tween(AppMotion.SLOW, easing = AppMotion.enter))
    Layout(
        content = { Box { list() }; Box { detail() } },
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val twoPane = width >= twoPaneMinWidth.toPx()
        val (at, gap) = window.splitAt(ratio, width.toDp().value)
        val left = if (twoPane) at.dp.roundToPx() else width
        val start = if (twoPane) (at + gap).dp.roundToPx() else 0
        val right = width - start
        val a = measurables[0].measure(constraints.copy(minWidth = left, maxWidth = left))
        val b = measurables[1].measure(constraints.copy(minWidth = right, maxWidth = right))
        layout(width, maxOf(a.height, b.height)) {
            if (twoPane) { a.place(0, 0); b.place(start, 0) } else {
                // 列表跟着退后一点，和系统转场的层次一致
                // 被完全盖住后移出屏幕，否则点详情的空白处会点到下面的列表。
                // 不能用「不放置」：Kuikly 里从没放置过的子项会画在左上角
                a.place(if (slide < 1f) (-width * 0.3f * slide).roundToInt() else -width, 0)
                b.place((width * (1 - slide)).roundToInt(), 0)
            }
        }
    }
}

/**
 * 半折叠立在桌上时分上下两区（视频 / 相机预览在上，操作在下），其他姿态叠成一屏：[bottom] 盖在 [top] 底部。
 * ```
 * TabletopLayout(top = { AppVideo(url) }, bottom = { Controls() })
 * ```
 * @param stacked 普通姿态下 [bottom] 是否排在 [top] 下方而不是盖住它
 */
@Composable
fun TabletopLayout(modifier: Modifier = Modifier, stacked: Boolean = false, top: @Composable () -> Unit, bottom: @Composable () -> Unit) {
    val window = LocalWindowInfo.current
    val tabletop = window.posture == Posture.TABLETOP
    Layout(content = { Box { top() }; Box { bottom() } }, modifier = modifier) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        if (tabletop) {
            val (at, gap) = window.foldAt(h.toDp().value)
            val y = (at + gap).dp.roundToPx()
            val a = measurables[0].measure(Constraints.fixed(w, at.dp.roundToPx()))
            val b = measurables[1].measure(Constraints.fixed(w, h - y))
            layout(w, h) { a.place(0, 0); b.place(0, y) }
        } else {
            val b = measurables[1].measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
            val a = measurables[0].measure(Constraints.fixed(w, if (stacked) h - b.height else h))
            layout(w, h) { a.place(0, 0); b.place(0, h - b.height) }
        }
    }
}
