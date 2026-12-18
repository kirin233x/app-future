package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.itemsIndexed
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.PagerState
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 顶部 Tab 栏（文字 + 下划线）。[scrollable] = true 时可横向滚动（话题、分类很多时），选中项自动滚到可见。
 */
@Composable
fun AppTabRow(
    titles: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    Box(modifier.fillMaxWidth().height(44.dp).background(AppColors.cardBg)) {
        if (scrollable) {
            val listState = rememberLazyListState()
            LaunchedEffect(selectedIndex) { listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0)) }
            LazyRow(state = listState, modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(titles) { i, t -> TabLabel(t, i == selectedIndex, Modifier.padding(horizontal = 10.dp)) { onSelect(i) } }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                titles.forEachIndexed { i, t -> TabLabel(t, i == selectedIndex, Modifier.weight(1f)) { onSelect(i) } }
            }
        }
    }
}

@Composable
private fun TabLabel(title: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.height(44.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(
            title,
            style = TextStyle(
                fontSize = if (selected) AppFonts.subtitle else AppFonts.body,
                color = if (selected) AppColors.textPrimary else AppColors.textSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            ),
        )
        Box(
            Modifier.padding(top = 4.dp).width(16.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                .background(if (selected) AppColors.brand else AppColors.cardBg),
        )
    }
}

/**
 * Tab + 左右滑动翻页（社区推荐 / 关注、订单状态、消息分类）。各页首次可见才组合；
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
    page: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.currentPage) { onPageChanged(state.currentPage) }
    Column(modifier.fillMaxSize()) {
        AppTabRow(titles, state.currentPage, scrollable = scrollableTabs) { scope.launch { state.animateScrollToPage(it) } }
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
