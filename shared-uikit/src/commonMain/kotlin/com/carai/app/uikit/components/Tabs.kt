package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.spring
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.PagerState
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class TabRowStyle {
    /** 文字 + 下划线，页面级分栏 */
    LINE,

    /** 胶囊底色，卡片 / 列表里的二级分类 */
    CAPSULE,
}

/**
 * 顶部 Tab 栏，指示器随选中项平移、宽度跟随文字。
 * ```
 * AppTabRow(listOf("推荐", "关注"), index) { index = it }
 * ```
 * @param scrollable 项多时横向滚动，选中项自动居中；false 时等分宽度，等分放不下（大字号、窄屏）时自动改成滚动
 * @param badges 下标 → 角标（"" 为红点）
 * @param position 外部驱动的指示器位置（如翻页进度，1.5 = 第 2、3 项正中间）；null 时按 [selectedIndex] 做弹性动画
 */
@Composable
fun AppTabRow(
    titles: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    style: TabRowStyle = TabRowStyle.LINE,
    badges: Map<Int, String> = emptyMap(),
    containerColor: Color = if (style == TabRowStyle.LINE) AppColors.cardBg else Color.Transparent,
    position: (() -> Float)? = null,
    onSelect: (Int) -> Unit,
) {
    if (titles.isEmpty()) return
    val auto = animateFloatAsState(selectedIndex.toFloat(), spring(dampingRatio = 0.82f, stiffness = 420f))
    val pos = position ?: { auto.value }
    BoxWithConstraints(modifier.fillMaxWidth().height(AppDimens.touchTarget).background(containerColor)) {
        val fontSize = if (style == TabRowStyle.LINE) AppFonts.body else AppFonts.caption
        val fits = with(LocalDensity.current) { titles.all { (fontSize * it.textUnits()).toDp() + TAB_PADDING * 2 <= maxWidth / titles.size } }
        if (!scrollable && fits) TabStrip(titles, selectedIndex, style, badges, equalWidth = true, pos, {}, onSelect)
        else {
            val viewport = constraints.maxWidth
            val list = rememberLazyListState()
            var centers by remember { mutableStateOf<List<Int>>(emptyList()) }
            LaunchedEffect(selectedIndex, centers, viewport) {
                centers.getOrNull(selectedIndex)?.let { list.animateScrollToItem(0, (it - viewport / 2).coerceAtLeast(0)) }
            }
            // 整条作为一个 item：指示器要跨项移动，不能拆成懒加载的多项
            LazyRow(Modifier.fillMaxSize(), state = list) {
                item { TabStrip(titles, selectedIndex, style, badges, equalWidth = false, pos, { if (it != centers) centers = it }, onSelect) }
            }
        }
    }
}

/** 估算文字有几个字宽：汉字算 1，字母数字算 0.6 */
private fun String.textUnits() = sumOf { if (it.code < 0x2E80) 0.6 else 1.0 }.toFloat()

/** 各项的中心与文字宽度，文字布局时算一次 */
@Immutable
private data class TabMetrics(val centers: List<Int>, val textWidths: List<Int>)

/** 指示器单独一层，跟手滑动时只有它在动；文字层不重新测量 */
@Composable
private fun TabStrip(
    titles: List<String>, selected: Int, style: TabRowStyle, badges: Map<Int, String>, equalWidth: Boolean,
    position: () -> Float, onCenters: (List<Int>) -> Unit, onSelect: (Int) -> Unit,
) {
    val line = style == TabRowStyle.LINE
    var metrics by remember { mutableStateOf<TabMetrics?>(null) }
    Box(if (equalWidth) Modifier.fillMaxWidth() else Modifier) {
        TabIndicatorLayer(line, position, { metrics }, Modifier.matchParentSize())
        Layout({ titles.forEachIndexed { i, t -> TabLabel(t, i == selected, line, badges[i]) { onSelect(i) } } }, if (equalWidth) Modifier.fillMaxWidth() else Modifier) { measurables, constraints ->
            val h = AppDimens.touchTarget.roundToPx()
            val n = titles.size
            val tabs = List(n) { measurables[it].measure(if (equalWidth) Constraints.fixed(constraints.maxWidth / n, h) else Constraints(minHeight = h, maxHeight = h)) }
            val lefts = IntArray(n)
            for (i in 1 until n) lefts[i] = lefts[i - 1] + tabs[i - 1].width
            val centers = List(n) { lefts[it] + tabs[it].width / 2 }
            val textPad = TAB_PADDING.roundToPx()
            metrics = TabMetrics(centers, List(n) { (measurables[it].maxIntrinsicWidth(h) - 2 * textPad).coerceAtLeast(0) })
            onCenters(centers)
            layout(if (equalWidth) constraints.maxWidth else lefts[n - 1] + tabs[n - 1].width, h) { tabs.forEachIndexed { i, tab -> tab.place(lefts[i], 0) } }
        }
    }
}

@Composable
private fun TabIndicatorLayer(line: Boolean, position: () -> Float, metrics: () -> TabMetrics?, modifier: Modifier) {
    Layout({ Box(Modifier.background(if (line) AppColors.brand else AppColors.brandSoft, RoundedCornerShape(50))) }, modifier) { measurables, constraints ->
        val h = constraints.maxHeight
        val m = metrics()
        if (m == null || m.centers.isEmpty()) return@Layout layout(constraints.maxWidth, h) {}
        val last = m.centers.lastIndex
        val p = position().coerceIn(0f, last.toFloat())
        val a = p.toInt()
        val b = (a + 1).coerceAtMost(last)
        val t = p - a
        fun width(i: Int) = if (line) (m.textWidths[i] * 0.6f).coerceAtLeast(16.dp.toPx()) else m.textWidths[i] + 2f * 14.dp.toPx()
        // 走到两项中间时拉长一点，像在“流”过去
        val stretch = if (line) abs(m.centers[b] - m.centers[a]) * 0.25f * sin(PI.toFloat() * t) else 0f
        val w = width(a) + (width(b) - width(a)) * t + stretch
        val cx = m.centers[a] + (m.centers[b] - m.centers[a]) * t
        val ih = (if (line) 3.dp else 30.dp).roundToPx()
        val indicator = measurables[0].measure(Constraints.fixed(w.roundToInt(), ih))
        layout(constraints.maxWidth, h) { indicator.place((cx - w / 2).roundToInt(), if (line) h - ih - 4.dp.roundToPx() else (h - ih) / 2) }
    }
}

private const val PRELOAD_INTERVAL = 600L

private val TAB_PADDING = 14.dp

@Composable
private fun TabLabel(title: String, selected: Boolean, line: Boolean, badge: String?, onClick: () -> Unit) {
    // 颜色直接切换：Kuikly 里改文字颜色会重新测量文字，做渐变就是每帧测量一次
    val color = if (!selected) AppColors.textSecondary else if (line) AppColors.textPrimary else AppColors.brand
    Box(
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = TAB_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title, maxLines = 1, softWrap = false,
            style = TextStyle(fontSize = if (line) AppFonts.body else AppFonts.caption, color = color, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        )
        // 角标不占宽度：贴在文字右上角外侧
        if (badge != null) Layout({ Badge(badge) }) { m, c ->
            val p = m[0].measure(Constraints())
            val w = (title.length * AppFonts.body.toPx()).roundToInt()
            layout(w.coerceAtMost(c.maxWidth), 24.dp.roundToPx()) { p.place(w + 1.dp.roundToPx(), if (badge.isEmpty()) 2.dp.roundToPx() else -2.dp.roundToPx()) }
        }
    }
}

/**
 * Tab + 左右滑动翻页（社区推荐 / 关注、订单状态、消息分类），指示器跟手。每页内部一般放 [PagingList]。
 * 首页显示后，其余页在空闲时逐个提前创建，之后一直保留：滑动切换时不用现场创建整页，也不会丢失滚动位置。
 * ```
 * TabPager(listOf("推荐", "关注")) { page -> PagingList(paginators[page]) { ... } }
 * ```
 * @param preload false = 滑到才创建、离开就销毁（页数很多，或每页都很重时）
 */
@Composable
fun TabPager(
    titles: List<String>,
    modifier: Modifier = Modifier,
    scrollableTabs: Boolean = false,
    state: PagerState = rememberPagerState { titles.size },
    onPageChanged: (Int) -> Unit = {},
    style: TabRowStyle = TabRowStyle.LINE,
    badges: Map<Int, String> = emptyMap(),
    preload: Boolean = true,
    page: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.currentPage) { onPageChanged(state.currentPage) }
    var keep by remember { mutableIntStateOf(0) }
    if (preload) LaunchedEffect(titles.size) {
        while (keep < titles.size - 1) {
            delay(PRELOAD_INTERVAL)
            // 手指正在翻页时不插队
            snapshotFlow { state.isScrollInProgress }.first { !it }
            keep++
        }
    }
    Column(modifier.fillMaxSize()) {
        AppTabRow(
            titles, state.currentPage, scrollable = scrollableTabs, style = style, badges = badges,
            position = { state.currentPage + state.currentPageOffsetFraction },
        ) { scope.launch { state.animateScrollToPage(it) } }
        AppDivider()
        HorizontalPager(state, Modifier.fillMaxWidth().weight(1f), beyondViewportPageCount = keep, key = { it }) { index -> page(index) }
    }
}
