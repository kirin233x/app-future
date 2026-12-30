package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.AppendStatus
import com.carai.app.core.paging.Paginator
import com.carai.app.core.paging.PagingState
import com.carai.app.core.perf.PageOutcome
import com.carai.app.core.util.GridMath
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.ReportPageLoad
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.PrefetchImages
import com.carai.app.uikit.util.RestoreScroll
import com.carai.app.uikit.util.ScrollPosition
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.calculateEndPadding
import com.tencent.kuikly.compose.foundation.layout.calculateStartPadding
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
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
import com.tencent.kuikly.compose.material3.PullToRefreshState
import com.tencent.kuikly.compose.material3.pullToRefreshItem
import com.tencent.kuikly.compose.material3.rememberPullToRefreshState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.platform.LocalLayoutDirection
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 分页列表：下拉刷新 + 滑到底自动加载更多 + 首屏 loading / 空 / 错误重试。数据来自 core 的 [Paginator]。
 *
 * ```
 * val scope = rememberSafeScope()
 * val paginator = remember { Paginator(scope, keyOf = { it.id }) { key, size -> graph.postRepository.list(key, size) } }
 * LaunchedEffect(Unit) { paginator.refresh() }
 * PagingList(paginator, key = { it.id }, header = { item { Banner(...) } }) { post -> PostCard(post) }
 * ```
 * @param emptyAction 空列表下方的引导按钮（如「去发布」）
 * @param header 列表头（Banner、筛选栏），在首屏 loading / 空态时也会显示
 * @param prefetch 距离底部还剩几项时开始加载下一页
 * @param restoreKey 传了就在 App 被系统回收后回到原来的位置，全局唯一；要同时传 [key]。
 * 同一个 [paginator] 换成 [PagingStaggeredGrid] 显示时也接着看同一条
 */
@Composable
fun <T> PagingList(
    paginator: Paginator<T>,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalSpacing: Dp = 0.dp,
    emptyText: String = i18n("ui_empty"),
    emptyAction: (@Composable () -> Unit)? = null,
    prefetch: Int = 3,
    restoreKey: String? = null,
    header: (LazyListScope.() -> Unit)? = null,
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    val s by paginator.state.collectAsState()
    ReportPageLoad(s)
    RefreshErrorToast(s)
    val pullState = rememberPullToRefreshState(s.refreshing && s.items.isNotEmpty())
    LoadMoreTrigger(s, prefetch, { state.layoutInfo.totalItemsCount }, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }) { paginator.loadMore() }

    if (restoreKey != null && key != null) RestoreScroll(
        restoreKey, paginator, key,
        // 数据前面有下拉刷新和表头，后面有一项底部状态
        ScrollPosition({ state.firstVisibleItemIndex - state.before(paginator) }, { state.firstVisibleItemScrollOffset }, { i -> state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == state.before(paginator) + i }?.size ?: 0 }, { state.isScrollInProgress }) { i, offset -> state.scrollToItem(state.before(paginator) + i, offset) },
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = belowRefreshHeader(contentPadding, verticalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    ) {
        refreshHeader(pullState, state) { paginator.refresh() }
        header?.invoke(this)
        when {
            // 没有表头时占满一屏，占位才能居中
            s.items.isEmpty() -> item { PagingPlaceholder(s, emptyText, emptyAction, if (header == null) Modifier.fillParentMaxHeight() else Modifier) { paginator.retry() } }
            else -> {
                items(s.items, key = key) { itemContent(it) }
                item { LoadMoreFooter(s) { paginator.retry() } }
            }
        }
    }
}

private fun LazyListState.before(paginator: Paginator<*>) = layoutInfo.totalItemsCount - paginator.state.value.items.size - 1

/** 有内容时刷新失败：保留内容，只提示 */
@Composable
internal fun RefreshErrorToast(state: PagingState<*>) {
    val overlay = LocalOverlay.current
    LaunchedEffect(state.refreshError) { state.refreshError?.let { if (state.items.isNotEmpty()) overlay.showError(it) } }
}

/** 按当前窗口宽度算列数：每列至少 [minItemWidth]，手机上恒为 2 列 */
@Composable
fun adaptiveColumns(minItemWidth: Dp = 200.dp, max: Int = 5): Int = GridMath.columnsFor(LocalWindowInfo.current.widthDp, minItemWidth.value, 8f, max).coerceAtLeast(2)

/**
 * 瀑布流分页（社区、商品），手机两列，折叠屏展开 / 平板自动加列。Kuikly 的下拉刷新只支持 LazyColumn，瀑布流用顶部 Tab 再次点击 / 刷新按钮调用
 * `paginator.refresh()`；加载更多、空态、错误与 [PagingList] 一致。[header] 占满整行（Banner、分类），加载中也显示。
 * @param restoreKey 同 [PagingList]
 * @param cover 一项的封面地址，传了就在往下滑时提前下载下一屏的封面
 */
@Composable
fun <T> PagingStaggeredGrid(
    paginator: Paginator<T>,
    modifier: Modifier = Modifier,
    columns: Int = adaptiveColumns(),
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    spacing: Dp = 8.dp,
    emptyText: String = i18n("ui_empty"),
    emptyAction: (@Composable () -> Unit)? = null,
    prefetch: Int = 4,
    restoreKey: String? = null,
    cover: ((T) -> String?)? = null,
    header: (@Composable () -> Unit)? = null,
    itemContent: @Composable LazyStaggeredGridItemScope.(T) -> Unit,
) {
    val s by paginator.state.collectAsState()
    ReportPageLoad(s)
    RefreshErrorToast(s)
    LoadMoreTrigger(s, prefetch, { state.layoutInfo.totalItemsCount }, { state.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: 0 }) { paginator.loadMore() }
    val before = if (header == null) 0 else 1
    if (restoreKey != null && key != null) RestoreScroll(
        restoreKey, paginator, key,
        ScrollPosition({ state.firstVisibleItemIndex - before }, { state.firstVisibleItemScrollOffset }, { i -> state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == before + i }?.size?.height ?: 0 }, { state.isScrollInProgress }) { i, offset -> state.scrollToItem(before + i, offset) },
    )
    if (cover != null) {
        PrefetchImages(paginator, { s.items.map(cover) }) {
            val shown = state.layoutInfo.visibleItemsInfo
            if (shown.isEmpty()) IntRange.EMPTY else (shown.minOf { it.index } - before)..(shown.maxOf { it.index } - before)
        }
    }
    if (header == null && s.items.isEmpty()) return PagingPlaceholder(s, emptyText, emptyAction, modifier) { paginator.retry() }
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
            s.items.isEmpty() -> item(span = StaggeredGridItemSpan.FullLine) { PagingPlaceholder(s, emptyText, emptyAction) { paginator.retry() } }
            else -> {
                items(s.items, key = key) { itemContent(it) }
                item(span = StaggeredGridItemSpan.FullLine) { LoadMoreFooter(s) { paginator.retry() } }
            }
        }
    }
}

/**
 * 能下拉刷新的列表：不分页的页面（首页、详情、订单）用它，分页的用 [PagingList]。用法和 LazyColumn 一样。
 * 进页面不要自动刷新，数据用 [rememberKept] / [rememberResource] 给。
 * ```
 * val home = rememberResource { repo.home() }
 * RefreshList(home.refreshing, home::reload, contentPadding = …) { item { … } }
 * ```
 * @param verticalSpacing 顶部内边距要不小于它；内容要贴着屏幕最上面时传 0，间距由每一项自己留
 * @param topInset 内容铺到状态栏下面、上面盖着顶栏时传顶栏的高度，转圈显示在它下面
 */
@Composable
fun RefreshList(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalSpacing: Dp = 0.dp,
    topInset: Dp = 0.dp,
    beyondBoundsItemCount: Int = 0,
    content: LazyListScope.() -> Unit,
) {
    val pull = rememberPullToRefreshState(refreshing)
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state, belowRefreshHeader(contentPadding, verticalSpacing), verticalArrangement = Arrangement.spacedBy(verticalSpacing), beyondBoundsItemCount = beyondBoundsItemCount) {
            // 首屏铺到屏幕顶部时，提示盖在上面、放在顶栏下面；要拉多远不跟着顶栏变高
            if (topInset > 0.dp) pullToRefreshItem(pull, onRefresh, state, refreshThreshold = RefreshHeight) { _, _, _ -> } else refreshHeader(pull, state, onRefresh)
            content()
        }
        if (topInset > 0.dp) Box(Modifier.align(Alignment.TopCenter).padding(top = topInset + 6.dp)) { RefreshIndicator(pull.pullProgress, refreshing) }
    }
}

/** 下拉刷新占第 0 项（高度为 0），它后面也会有一份间距：从顶部内边距里扣掉，保证首项离顶部正好是 [padding] */
@Composable
private fun belowRefreshHeader(padding: PaddingValues, spacing: Dp): PaddingValues {
    val dir = LocalLayoutDirection.current
    val top = (padding.calculateTopPadding() - spacing).coerceAtLeast(0.dp)
    return PaddingValues(padding.calculateStartPadding(dir), top, padding.calculateEndPadding(dir), padding.calculateBottomPadding())
}

/**
 * 下拉刷新头，放在 LazyColumn 的第一项（[PagingList] 和 [RefreshList] 已内置，一般不直接用）。
 * ```
 * val pull = rememberPullToRefreshState(refreshing)
 * LazyColumn(state = listState) { refreshHeader(pull, listState) { reload() }; items(…) }
 * ```
 */
fun LazyListScope.refreshHeader(state: PullToRefreshState, listState: LazyListState, onRefresh: () -> Unit) {
    pullToRefreshItem(state, onRefresh, listState, refreshThreshold = RefreshHeight) { progress, refreshing, _ -> RefreshIndicator(progress, refreshing) }
}

private val RefreshHeight = 60.dp

/** 下拉时圆弧随距离画满，到位后提示松手；刷新中变为旋转圆环 */
@Composable
fun RefreshIndicator(progress: Float, refreshing: Boolean, modifier: Modifier = Modifier) {
    if (!refreshing && progress <= 0f) return
    val color = AppColors.brand
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        if (refreshing) LoadingSpinner(size = 18.dp, color = color, strokeWidth = 2.dp)
        else Canvas(Modifier.size(18.dp)) {
            val stroke = 2.dp.toPx()
            drawArc(color.copy(alpha = 0.3f + 0.7f * progress), -90f, 320f * progress, false, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text(if (refreshing) i18n("ui_refreshing") else if (progress >= 1f) i18n("ui_release_to_refresh") else i18n("ui_pull_to_refresh"), color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
    }
}

/** 列表底部：加载中 / 失败点击重试 / 没有更多。三种状态同高，切换时列表不跳动 */
@Composable
fun LoadMoreFooter(state: PagingState<*>, onRetry: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(AppDimens.touchTarget + AppDimens.space1), contentAlignment = Alignment.Center) {
        when (state.append) {
            AppendStatus.LOADING -> FooterRow { LoadingSpinner(size = 16.dp, color = AppColors.textSecondary, strokeWidth = 2.dp); FooterText(i18n("ui_loading")) }
            AppendStatus.ERROR -> RetryRow(onClick = onRetry)
            AppendStatus.END -> AppDivider(Modifier.width(180.dp), text = i18n("ui_no_more"))
            AppendStatus.IDLE -> Unit
        }
    }
}

/** 页面里的一小块加载失败时用，点一下重试；整页失败用 [ErrorView] */
@Composable
fun RetryRow(modifier: Modifier = Modifier, text: String = i18n("ui_load_failed_tap_to_retry"), onClick: () -> Unit) {
    Box(modifier.throttleClick(onClick = onClick).height(AppDimens.touchTarget).padding(horizontal = AppDimens.space4), contentAlignment = Alignment.Center) {
        FooterRow { AppIcon(AppIcons.REFRESH, size = AppDimens.iconS, tint = AppColors.brand); FooterText(text, AppColors.brand) }
    }
}

/** 列表还没有内容时：加载中、失败、空 */
@Composable
internal fun PagingPlaceholder(s: PagingState<*>, emptyText: String, emptyAction: (@Composable () -> Unit)?, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    val error = s.refreshError
    when {
        s.isInitialError && error != null -> ErrorView(error, modifier, onRetry)
        s.isEmpty -> EmptyView(emptyText, modifier, action = emptyAction)
        else -> LoadingView(modifier)
    }
}

@Composable
private fun FooterRow(content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) { content() }
}

@Composable
private fun FooterText(text: String, color: Color = AppColors.textSecondary) = Text(text, color = color, fontSize = AppFonts.caption, maxLines = 1)

/** 还没开始加载时也算在等 */
@Composable
internal fun ReportPageLoad(s: PagingState<*>) = ReportPageLoad(
    when {
        s.items.isNotEmpty() -> PageOutcome.CONTENT
        s.isInitialError -> PageOutcome.ERROR
        s.isEmpty -> PageOutcome.EMPTY
        else -> null
    },
)

/** 可见的最后一项接近末尾时触发加载更多 */
@Composable
internal fun LoadMoreTrigger(s: PagingState<*>, prefetch: Int, total: () -> Int, lastVisible: () -> Int, loadMore: () -> Unit) {
    val nearEnd by remember { derivedStateOf { total() > 0 && lastVisible() >= total() - 1 - prefetch } }
    LaunchedEffect(nearEnd, s.items.size, s.append, s.refreshing) {
        if (nearEnd && s.append == AppendStatus.IDLE && !s.refreshing) loadMore()
    }
}
