# 分页 `core.paging`

## 职责
列表分页的状态机：首屏加载、下拉刷新、加载更多、失败重试、到底、去重。纯 Kotlin，可单测；UI 侧由 uikit 的 `PagingList` / `PagingStaggeredGrid` 直接渲染。

## 入口
`Paginator(scope, pageSize = 20, keyOf = { it.id }, source)`，`scope` 用页面的 `rememberSafeScope()`。

## 对外接口
| 类型 / 方法 | 说明 |
|---|---|
| `fun interface PageSource<T> { suspend fun load(key: String?, pageSize): AppResult<Page<T>> }` | 游标分页：`key` 为 null 表示第一页；`Page(items, nextKey)`，`nextKey = null` 表示到底 |
| `PageSource.byPageNumber(firstPage = 1) { page, size -> AppResult<List<T>> }` | 页码分页的适配；返回条数 < size 视为到底 |
| `Paginator.state: StateFlow<PagingState<T>>` | `items / refreshing / refreshError / append / appendError / loaded`，派生 `isEmpty / isInitialLoading / isInitialError / endReached` |
| `AppendStatus` | `IDLE / LOADING / ERROR / END` |
| `refresh()` | 重新加载第一页；保留旧数据直到新数据返回；作废进行中的加载（旧结果丢弃） |
| `loadMore()` | 未加载完首屏、加载中、到底、出错时忽略 |
| `retry()` | 首屏失败 → refresh；加载更多失败 → 再加载一次 |
| `update { list -> }` / `updateItem(pred) { }` | 本地改数据（点赞、删除）不重新请求 |

## 用法示例
```kotlin
// domain：仓库直接返回 Page
suspend fun posts(cursor: String?, size: Int): AppResult<Page<Post>>

// 页面
val paginator = remember { Paginator(scope, keyOf = { it.id }) { key, size -> graph.community.communityRepository.posts(key, size) } }
LaunchedEffect(Unit) { paginator.refresh() }
PagingList(paginator, key = { it.id }) { post -> PostCard(post) }
// 点赞
paginator.updateItem({ it.id == id }) { it.copy(liked = true, likes = it.likes + 1) }
```

**下一屏的封面提前下载**：瀑布流传 `cover = { it.images.firstOrNull() }`。往下滑时把下一屏（最多 8 张）的封面先下到三端的磁盘缓存，不影响加载下一页的时机。

- 调度在 `core.imagePrefetch`（`ImagePrefetch`），所有列表共用一份预算：同时 2 张，每分钟 60 张，移动网络减半。
- 屏幕上的图片优先，有一张没出来就不开始新的；往回滑、切 Tab、打开别的页面、换账号时取消还没开始的，已经开始的下载不中断，留在缓存里。
- 断网、内存紧张时停；有一张失败或超过 4 秒，停 30 秒。
- 用处有多大看埋点 `perf_prefetch`：`loaded` 下了几张、`used` 其中显示过几张、`failed`。`loaded - used` 就是白花的流量（张数）。
- 不想要就去掉 `cover`。

空列表要给用户一个去处时传 `emptyAction`（如「去发布」按钮），显示在 `emptyText` 下方。

## 测试
`FoundationTest`（刷新 / 加载更多 / 到底 / 去重；失败重试；过期刷新结果被丢弃；空列表）。预取：`ImagePrefetchTest`、`PagePreviewTest.coversAreReadyBeforeTheyAppear`。

## 注意
- 瀑布流（`PagingStaggeredGrid`）没有下拉刷新：Kuikly 的 `pullToRefreshItem` 只支持 LazyColumn，用 Tab 再次点击或刷新按钮调 `refresh()`。
- 跨页面刷新（发帖成功后刷新社区列表）用 [event](event.md)。
