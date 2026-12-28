package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.uikit.util.PrefetchImages
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.grid.GridCells
import com.tencent.kuikly.compose.foundation.lazy.grid.GridItemSpan
import com.tencent.kuikly.compose.foundation.lazy.grid.LazyGridItemScope
import com.tencent.kuikly.compose.foundation.lazy.grid.LazyGridState
import com.tencent.kuikly.compose.foundation.lazy.grid.LazyVerticalGrid
import com.tencent.kuikly.compose.foundation.lazy.grid.items
import com.tencent.kuikly.compose.foundation.lazy.grid.rememberLazyGridState
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 等高网格分页（相册、表情）：严格按从左到右、从上到下的顺序排。
 * [PagingStaggeredGrid] 会把下一项放进最短的一列，顺序会乱，要看先后顺序的内容用这个。其余参数与它相同。
 */
@Composable
fun <T> PagingGrid(
    paginator: Paginator<T>,
    columns: Int,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 8.dp,
    emptyText: String = i18n("ui_empty"),
    cover: ((T) -> String?)? = null,
    itemContent: @Composable LazyGridItemScope.(T) -> Unit,
) {
    val s by paginator.state.collectAsState()
    ReportPageLoad(s)
    RefreshErrorToast(s)
    LoadMoreTrigger(s, columns * 4, { state.layoutInfo.totalItemsCount }, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }) { paginator.loadMore() }
    if (cover != null) PrefetchImages(paginator, { s.items.map(cover) }) {
        val shown = state.layoutInfo.visibleItemsInfo
        if (shown.isEmpty()) IntRange.EMPTY else shown.first().index..shown.last().index
    }
    LazyVerticalGrid(
        GridCells.Fixed(columns), modifier.fillMaxSize(), state,
        contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(spacing), horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        when {
            s.isInitialLoading -> item(span = { GridItemSpan(maxLineSpan) }) { LoadingView() }
            s.isInitialError -> item(span = { GridItemSpan(maxLineSpan) }) { ErrorView(s.refreshError!!) { paginator.retry() } }
            s.isEmpty -> item(span = { GridItemSpan(maxLineSpan) }) { EmptyView(emptyText) }
            else -> {
                items(s.items, key = key) { itemContent(it) }
                item(span = { GridItemSpan(maxLineSpan) }) { LoadMoreFooter(s) { paginator.retry() } }
            }
        }
    }
}
