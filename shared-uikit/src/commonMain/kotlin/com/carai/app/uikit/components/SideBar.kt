package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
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
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SideBarItemHeight = 52.dp

/**
 * 侧边分类栏（商品分类、设置分组）。选中底块平移过去，选中项自动滚到可见。
 * 与右侧内容联动用 [LinkedSections]。
 */
@Composable
fun SideBar(titles: List<String>, selectedIndex: Int, modifier: Modifier = Modifier, width: Dp = 88.dp, badges: Map<Int, String> = emptyMap(), onSelect: (Int) -> Unit) {
    val list = rememberLazyListState()
    val pos = animateFloatAsState(selectedIndex.toFloat(), spring(dampingRatio = 0.85f, stiffness = 420f))
    val itemPx = with(LocalDensity.current) { SideBarItemHeight.roundToPx() }
    // 选中项保持在上方第 4 格左右，前后都露出几项
    LaunchedEffect(selectedIndex) { list.animateScrollToItem(0, (selectedIndex - 3).coerceAtLeast(0) * itemPx) }
    LazyColumn(modifier.width(width).fillMaxHeight().background(AppColors.pageBg), state = list) {
        item {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.offset { IntOffset(0, (pos.value * SideBarItemHeight.toPx()).roundToInt()) }.fillMaxWidth().height(SideBarItemHeight).background(AppColors.cardBg), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.size(3.dp, 18.dp).background(AppColors.brand, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)))
                }
                Column {
                    titles.forEachIndexed { i, t ->
                        val selected = i == selectedIndex
                        val color by animateColorAsState(if (selected) AppColors.brand else AppColors.textBody, tween(AppMotion.FAST))
                        Box(
                            Modifier.fillMaxWidth().height(SideBarItemHeight).clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) }.padding(horizontal = AppDimens.space2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(t, maxLines = 2, style = TextStyle(fontSize = AppFonts.caption, color = color, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center))
                            badges[i]?.let { Badge(it, Modifier.align(Alignment.TopEnd).padding(top = 2.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/** 一个分组：标题 + 若干项 */
class LinkedSection<T>(val title: String, val items: List<T>, val badge: String? = null)

/** 分组列表与导航（侧栏 / 吸顶 Tab）的双向联动：点导航滚到分组，滚动列表反过来更新 [current] */
@Stable
class SectionLinkState internal constructor(val list: LazyListState, private val starts: List<Int>) {
    private var target by mutableStateOf<Int?>(null)
    private var settledAt by mutableStateOf<Pair<Int, Int>?>(null)

    private val position get() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset

    val current: Int by derivedStateOf {
        val t = target
        when {
            // 点击后一直高亮目标：滚动途中不沿路跳，末尾几组滚不到顶也能选中；用户再次滚动后才改由位置决定
            t != null && (settledAt == null || settledAt == position) -> t
            !list.canScrollForward && list.firstVisibleItemIndex > 0 -> starts.lastIndex
            else -> starts.indexOfLast { it <= list.firstVisibleItemIndex }.coerceAtLeast(0)
        }
    }

    suspend fun scrollTo(section: Int) {
        settledAt = null
        target = section
        list.animateScrollToItem(starts[section])
        // 原生滚动停稳后位置还会微调一次
        delay(120)
        settledAt = position
    }
}

/** @param sizes 每组的项数（不含组标题）；[headerItems] 分组之前的列表项数 */
@Composable
fun rememberSectionLink(sizes: List<Int>, list: LazyListState = rememberLazyListState(), headerItems: Int = 0): SectionLinkState =
    remember(sizes, list, headerItems) {
        var at = headerItems
        SectionLinkState(list, sizes.map { n -> at.also { at += n + 1 } })
    }

enum class SectionNav { SIDE, TOP }

/**
 * 导航 + 分组列表双向联动：[SectionNav.SIDE] 左侧分类栏（商品分类、选配），[SectionNav.TOP] 顶部锚点 Tab（商品详情、长表单）。
 * ```
 * LinkedSections(listOf(LinkedSection("座椅", seats), …)) { ProductRow(it) }
 * ```
 */
@Composable
fun <T> LinkedSections(
    sections: List<LinkedSection<T>>,
    modifier: Modifier = Modifier,
    nav: SectionNav = SectionNav.SIDE,
    contentPadding: PaddingValues = PaddingValues(AppDimens.space3),
    item: @Composable (T) -> Unit,
) {
    val sizes = remember(sections) { sections.map { it.items.size } }
    val link = rememberSectionLink(sizes)
    val scope = rememberCoroutineScope()
    val titles = remember(sections) { sections.map { it.title } }
    val badges = remember(sections) { sections.mapIndexedNotNull { i, s -> s.badge?.let { i to it } }.toMap() }
    val body: @Composable (Modifier) -> Unit = { m ->
        LazyColumn(m.background(AppColors.cardBg), state = link.list, contentPadding = contentPadding) {
            sections.forEach { s ->
                item { SubHeader(s.title) }
                items(s.items) { item(it) }
            }
        }
    }
    val select: (Int) -> Unit = { scope.launch { link.scrollTo(it) } }
    if (nav == SectionNav.SIDE) Row(modifier) {
        SideBar(titles, link.current, badges = badges, onSelect = select)
        body(Modifier.weight(1f).fillMaxHeight())
    } else Column(modifier) {
        AppTabRow(titles, link.current, scrollable = titles.size > 4, badges = badges, onSelect = select)
        AppDivider()
        body(Modifier.weight(1f).fillMaxWidth())
    }
}
