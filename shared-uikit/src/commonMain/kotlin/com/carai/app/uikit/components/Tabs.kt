package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.spring
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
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
import com.tencent.kuikly.compose.ui.draw.clip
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
 * @param scrollable 项多时横向滚动，选中项自动居中；false 时等分宽度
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
    Box(modifier.fillMaxWidth().height(AppDimens.touchTarget).background(containerColor)) {
        if (!scrollable) TabStrip(titles, selectedIndex, style, badges, equalWidth = true, pos, {}, onSelect)
        else BoxWithConstraints(Modifier.fillMaxSize()) {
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

/** 子节点：0 指示器，1.. 各项。位置在 place 阶段读取，滑动时不重组 */
@Composable
private fun TabStrip(
    titles: List<String>, selected: Int, style: TabRowStyle, badges: Map<Int, String>, equalWidth: Boolean,
    position: () -> Float, onCenters: (List<Int>) -> Unit, onSelect: (Int) -> Unit,
) {
    val line = style == TabRowStyle.LINE
    Layout(
        content = {
            Box(Modifier.background(if (line) AppColors.brand else AppColors.brandSoft, RoundedCornerShape(50)))
            titles.forEachIndexed { i, t -> TabLabel(t, i == selected, line, badges[i]) { onSelect(i) } }
        },
        modifier = if (equalWidth) Modifier.fillMaxWidth() else Modifier,
    ) { measurables, constraints ->
        val h = AppDimens.touchTarget.roundToPx()
        val n = titles.size
        val tabs = List(n) {
            measurables[it + 1].measure(if (equalWidth) Constraints.fixed(constraints.maxWidth / n, h) else Constraints(minHeight = h, maxHeight = h))
        }
        val textPad = TAB_PADDING.roundToPx()
        val texts = List(n) { (measurables[it + 1].maxIntrinsicWidth(h) - 2 * textPad).coerceAtLeast(0) }
        val lefts = IntArray(n)
        for (i in 1 until n) lefts[i] = lefts[i - 1] + tabs[i - 1].width
        val centers = List(n) { lefts[it] + tabs[it].width / 2 }
        onCenters(centers)

        val p = position().coerceIn(0f, n - 1f)
        val a = p.toInt()
        val b = (a + 1).coerceAtMost(n - 1)
        val t = p - a
        fun width(i: Int) = if (line) (texts[i] * 0.6f).coerceAtLeast(16.dp.toPx()) else texts[i] + 2f * 14.dp.toPx()
        // 走到两项中间时拉长一点，像在“流”过去
        val stretch = if (line) abs(centers[b] - centers[a]) * 0.25f * sin(PI.toFloat() * t) else 0f
        val w = width(a) + (width(b) - width(a)) * t + stretch
        val cx = centers[a] + (centers[b] - centers[a]) * t
        val ih = (if (line) 3.dp else 30.dp).roundToPx()
        val indicator = measurables[0].measure(Constraints.fixed(w.roundToInt(), ih))
        layout(if (equalWidth) constraints.maxWidth else lefts[n - 1] + tabs[n - 1].width, h) {
            indicator.place((cx - w / 2).roundToInt(), if (line) h - ih - 4.dp.roundToPx() else (h - ih) / 2)
            tabs.forEachIndexed { i, tab -> tab.place(lefts[i], 0) }
        }
    }
}

private val TAB_PADDING = 14.dp

@Composable
private fun TabLabel(title: String, selected: Boolean, line: Boolean, badge: String?, onClick: () -> Unit) {
    val target = if (!selected) AppColors.textSecondary else if (line) AppColors.textPrimary else AppColors.brand
    val color by animateColorAsState(target, tween(AppMotion.FAST))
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
 * Tab + 左右滑动翻页（社区推荐 / 关注、订单状态、消息分类），指示器跟手。各页首次可见才组合；
 * 每页内部一般放 [PagingList]。
 * ```
 * TabPager(listOf("推荐", "关注")) { page -> PagingList(paginators[page]) { ... } }
 * ```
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
    page: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.currentPage) { onPageChanged(state.currentPage) }
    Column(modifier.fillMaxSize()) {
        AppTabRow(
            titles, state.currentPage, scrollable = scrollableTabs, style = style, badges = badges,
            position = { state.currentPage + state.currentPageOffsetFraction },
        ) { scope.launch { state.animateScrollToPage(it) } }
        AppDivider()
        HorizontalPager(state, Modifier.fillMaxWidth().weight(1f), key = { it }) { index -> page(index) }
    }
}

/** 分段选择器（两到四个选项的切换，如「日 / 周 / 月」） */
@Composable
fun SegmentedControl(options: List<String>, selectedIndex: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(8.dp)).background(AppColors.subtleBg).padding(2.dp)) {
        options.forEachIndexed { i, text ->
            val selected = i == selectedIndex
            Box(
                Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (selected) AppColors.cardBg else AppColors.subtleBg).clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(text, style = TextStyle(fontSize = AppFonts.caption, color = if (selected) AppColors.textPrimary else AppColors.textSecondary,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal))
            }
        }
    }
}
