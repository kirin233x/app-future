# 缓存与离线 `core.cache` + `core.offline` + `core.network`

## 职责
- **缓存**：接口数据存本地，实现「先展示缓存，再刷新网络」和「断网时有得看」。存在独立的 KV 实例 `KvIds.CACHE`，清缓存不影响登录态和设置。
- **离线写队列**：断网时把点赞、评论等操作存下来，恢复后按顺序提交，进程重启后继续。
- **网络状态**：`core.network.online: StateFlow<Boolean>`，由三端系统事件驱动。

## 缓存 `CacheStore`
| 方法 | 说明 |
|---|---|
| `namespace(name, version = 1, perUser = false)` | 每个业务一个命名空间。模型不兼容时 `version` 加 1，旧缓存自动作废；`perUser` 按登录用户隔离 |
| `load(key, serializer, maxAgeMs, policy, fetch): Flow<AppResult<Cached<T>>>` | 按策略读取，可能先后发出两份数据 |
| `fetch(key, serializer, maxAgeMs, policy = NETWORK_FIRST, fetch): AppResult<Cached<T>>` | 只要一个结果（Paginator、UseCase） |
| `put` / `get(key, serializer, maxAgeMs)` / `getEntry` / `isExpired` | 直接读写 |
| `remove(key)` / `removePrefix(prefix)` / `clear()` | 删除；命名空间上调用只影响自己 |
| `clearUserData()` | 删除所有 `perUser` 缓存，登出时 `AppGraph` 已调用 |
| `stats(): CacheStats` | 条数与字符数 |

`Cached(value, fromCache, savedAtMillis, stale)`：`stale = true` 表示可能过时，页面用 `OfflineBanner(savedAt)` 提示。
超出 `CacheLimits`（默认 300 条 / 400 万字符）时淘汰最久没用的。

| `CachePolicy` | 行为 | 适合 |
|---|---|---|
| `CACHE_FIRST` | 未过期只用缓存；过期请求网络，够不着服务器时退回过期缓存 | 配置、Banner |
| `CACHE_THEN_NETWORK` | 有缓存先发，再发网络结果；网络失败再发一次 Failure，页面保留数据只提示 | 车况、首页 |
| `NETWORK_FIRST` | 先请求网络，够不着服务器时用缓存 | 分页列表 |
| `NETWORK_ONLY` | 只请求网络，成功后写缓存 | 手动刷新 |

「够不着服务器」= 断网、超时、5xx、408、429；4xx 和业务错误是明确答复，不会用缓存掩盖。请求期间切换了账号，旧账号的结果不写缓存。

```kotlin
class RemoteOrderRepository(private val http: HttpClient, cache: CacheStore) {
    private val cache = cache.namespace("order", version = 1, perUser = true)
    fun detail(id: String) = cache.load("detail:$id", Order.serializer(), maxAgeMs = 60_000) { http.get<Order>("/orders/$id") }
}
```

只是存某个接口的原样响应、需要时自己读，不用写这些：请求时带 `HttpCache.STORE`，见 [network.md](network.md#接口缓存)。

## 共用的数据 `KeptData`
几个页面都要用的一份数据：第一次用到时加载，之后切 Tab、开新页面直接用。只在内存里，要下次启动还能看的用 `CacheStore`。

| 接口 | 说明 |
|---|---|
| `ensure()` | 有就直接返回；没有、过期了、换了账号或语言才请求。同时要的只请求一次 |
| `freshen(maxAgeMillis)` | 静默更新：不到这么久的直接用，更旧的重新请求；期间和失败时都显示原来的 |
| `refresh()` | 一定重新请求，用户下拉时用；失败时原来的还在 |
| `expire()` | 数据可能已经变了：先照样显示，下次 `ensure()` 时重新请求 |
| `update { }` / `clear()` | 本地修改 / 退出登录时清空 |

页面里用 `rememberKept(kept)`，配合下拉刷新列表 `RefreshList`。**进页面、切 Tab 直接显示已有的，不出现加载中，用户下拉才显示刷新**；会被别处改变的，由改变它的地方调 `expire()`。例子：`graph.carSale.models`、`CarOrders`。

下拉刷新全 App 一个样：拉过 60dp 就刷新，不用松手；内容自己弹回去，顶上只留一个小圆片转。不要用 Kuikly 自带的 `pullToRefreshItem`：手指按在横滑容器上时它不会触发，刷新很快返回时会来回弹。首屏铺到屏幕最上面的页面，要在首屏上方多画一截，往下拉时不露黑边（参考 `Showroom.kt` 的 `Overscroll`）。

数据会自己变的（订单进度、价格、车况），页面里加一行静默更新：
```kotlin
KeepFresh(5 * 60_000L) { graph.carSale.orders.freshen(5 * 60_000L) }
```
显示出来时检查一次，之后隔一段时间检查一次；切走、进后台、被别的页面盖住时停掉。

## 离线写队列 `OfflineQueue`
```kotlin
class LikeHandler(private val repo: CommunityRepository, private val events: EventBus) : OfflineHandler<Post>(TYPE, Post.serializer()) {
    override suspend fun execute(payload: Post, task: OfflineTask) = repo.like(payload.id, payload.liked, task.id) // task.id = 幂等键
    override fun onDropped(payload: Post, reason: DropReason, error: AppError?) { /* 把乐观更新改回去 */ }
}
core.offline.register(LikeHandler(repo, events))                                             // 业务里不用自己调：写进 XxxGraph.offlineHandlers
core.offline.enqueue(LikeHandler.TYPE, post, Post.serializer(), mergeKey = "like:${post.id}") // 同一 mergeKey 只保留最后一条
```
| 情况 | 处理 |
|---|---|
| 断网、登录失效 | 保留，不计次数；网络恢复 / 重新登录后继续 |
| 5xx | 退避重试，最多 10 次后放弃（`EXHAUSTED`） |
| 4xx、业务错误 | 立即放弃（`REJECTED`） |
| 超过 7 天 | 放弃（`EXPIRED`） |
| 换了账号 | 只提交入队用户自己的任务 |
| 队列满 200 条 | `enqueue` 返回 null，要提示用户 |

**只用于「晚一点成功也对」的操作。控车、支付、提交订单不能进队列**：恢复网络时用户可能已经不想做了。

完整示例：`domain/community/Community.kt`（信息流缓存 + 离线点赞）。

## 网络状态 `NetworkMonitor`
`online` / `type` / `isOnline`。读不到类型时按在线处理：它只用于提示和触发重试，**不要在请求前判断它来决定发不发请求**，以请求结果为准。
`simulateOffline(true)` 模拟断网（演示页、单测），请求会直接失败。

## 测试
`OfflineTest`（策略、淘汰、版本、按用户隔离、队列的各种失败）、`InfraTest`（社区仓库离线读写）。

## 注意
时间统一用注入的 `AppClock`；不要缓存 token 等敏感数据。
