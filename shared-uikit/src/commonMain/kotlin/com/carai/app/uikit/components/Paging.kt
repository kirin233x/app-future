package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.paging.AppendStatus
import com.carai.app.core.paging.Paginator
import com.carai.app.core.paging.PagingState
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyItemScope
import com.tencent.kuikly.compose.foundation.lazy.LazyListScope
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.items
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.material3.pullToRefreshItem
import com.tencent.kuikly.compose.material3.rememberPullToRefreshState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 分页列表：下拉刷新 + 滑到底自动加载更多 + 首屏 loading / 空 / 错误重试。数据来自 core 的 [Paginator]。
 *
 * ```
 * val scope = rememberCoroutineScope()
 * val paginator = remember { Paginator(scope, keyOf = { it.id }) { key, size -> graph.postRepository.list(key, size) } }
 * LaunchedEffect(Unit) { paginator.refresh() }
 * PagingList(paginator, key = { it.id }, header = { item { Banner(...) } }) { post -> PostCard(post) }
 * ```
 * @param header 列表头（Banner、筛选栏），在首屏 loading / 空态时也会显示
 * @param prefetch 距离底部还剩几项时开始加载下一页
 */
@Composable
fun <T> PagingList(
    paginator: Paginator<T>,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalSpacing: Dp = 0.dp,
    emptyText: String = "暂无内容",
    prefetch: Int = 3,
    header: (LazyListScope.() -> Unit)? = null,
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    val s by paginator.state.collectAsState()
    val pullState = rememberPullToRefreshState(s.refreshing && s.items.isNotEmpty())
    LoadMoreTrigger(s, prefetch, { state.layoutInfo.totalItemsCount }, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }) { paginator.loadMore() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    ) {
        pullToRefreshItem(state = pullState, onRefresh = { paginator.refresh() }, scrollState = state)
        header?.invoke(this)
        when {
            s.isInitialLoading -> item { LoadingView() }
            s.isInitialError -> item { ErrorView(s.refreshError!!.userMessage) { paginator.retry() } }
            s.isEmpty -> item { EmptyView(emptyText) }
            else -> {
                items(s.items, key = key) { itemContent(it) }
                item { LoadMoreFooter(s) { paginator.retry() } }
            }
        }
    }
}

/**
 * 双列瀑布流分页（社区、商品）。Kuikly 的下拉刷新只支持 LazyColumn，瀑布流用顶部 Tab 再次点击 / 刷新按钮调用
 * `paginator.refresh()`；加载更多、空态、错误与 [PagingList] 一致。[header] 占满整行（Banner、分类），加载中也显示。
 */
@Composable
fun <T> PagingStaggeredGrid(
    paginator: Paginator<T>,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    spacing: Dp = 8.dp,
    emptyText: String = "暂无内容",
    prefetch: Int = 4,
    header: (@Composable () -> Unit)? = null,
    itemContent: @Composable LazyStaggeredGridItemScope.(T) -> Unit,
) {
    val s by paginator.state.collectAsState()
    LoadMoreTrigger(s, prefetch, { state.layoutInfo.totalItemsCount }, { state.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: 0 }) { paginator.loadMore() }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        verticalItemSpacing = spacing,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        if (header != null) item(key = "header", span = StaggeredGridItemSpan.FullLine) { header() }
        when {
            s.isInitialLoading -> item(span = StaggeredGridItemSpan.FullLine) { LoadingView() }
            s.isInitialError -> item(span = StaggeredGridItemSpan.FullLine) { ErrorView(s.refreshError!!.userMessage) { paginator.retry() } }
            s.isEmpty -> item(span = StaggeredGridItemSpan.FullLine) { EmptyView(emptyText) }
            else -> {
                items(s.items, key = key) { itemContent(it) }
                item(span = StaggeredGridItemSpan.FullLine) { LoadMoreFooter(s) { paginator.retry() } }
            }
        }
    }
}

/** 列表底部：加载中 / 失败点击重试 / 没有更多 */
@Composable
fun LoadMoreFooter(state: PagingState<*>, onRetry: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
        val style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary)
        when (state.append) {
            AppendStatus.LOADING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), color = AppColors.textSecondary, strokeWidth = 2.dp)
                Text("加载中…", style = style)
            }
            AppendStatus.ERROR -> Text("加载失败，点击重试", Modifier.clickable(onClick = onRetry), style = style.copy(color = AppColors.brand))
            AppendStatus.END -> Text("— 没有更多了 —", style = style)
            AppendStatus.IDLE -> Unit
        }
    }
}

/** 可见的最后一项接近末尾时触发加载更多 */
@Composable
private fun LoadMoreTrigger(s: PagingState<*>, prefetch: Int, total: () -> Int, lastVisible: () -> Int, loadMore: () -> Unit) {
    val nearEnd by remember { derivedStateOf { total() > 0 && lastVisible() >= total() - 1 - prefetch } }
    LaunchedEffect(nearEnd, s.items.size, s.append) {
        if (nearEnd && s.append == AppendStatus.IDLE && !s.refreshing) loadMore()
    }
}
