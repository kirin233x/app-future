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

空列表要给用户一个去处时传 `emptyAction`（如「去发布」按钮），显示在 `emptyText` 下方。

## 测试
`FoundationTest`（刷新 / 加载更多 / 到底 / 去重；失败重试；过期刷新结果被丢弃；空列表）。

## 注意
- 瀑布流（`PagingStaggeredGrid`）没有下拉刷新：Kuikly 的 `pullToRefreshItem` 只支持 LazyColumn，用 Tab 再次点击或刷新按钮调 `refresh()`。
- 跨页面刷新（发帖成功后刷新社区列表）用 [event](event.md)。
