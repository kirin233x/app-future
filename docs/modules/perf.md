# 性能监控 `core.perf`

## 职责
采集耗时并经埋点上报（事件名 `perf_*`，用户未同意隐私协议时不上报）。掉帧、卡死、内存由原生 APM SDK 采集更准，这里不做。

| 事件 | 来源 | 参数 |
|---|---|---|
| `perf_startup` | 进程启动 → 第一个 Kuikly 页面的首帧，每次启动一条 | `duration` |
| `perf_startup_task` | 超过 100 毫秒的启动任务（[startup](startup.md)） | `duration` `task` |
| `perf_page` | 页面创建 → 首帧，BasePage 自动 | `duration` `page` |
| `perf_content` | 页面创建 → 首个有效内容，BasePage 自动 | `duration` `page` `result`：`content` / `empty` / `error` / `left`（没出内容就离开） |
| `perf_trace` | 抽样上报的操作追踪，见 [trace](trace.md) | `trace_id` `name` `duration` `status` `spans` |
| `perf_http` | 超过 3 秒或 5xx 的请求 | `duration` `api`（去掉了参数和 id）`status` |
| 自定义 | `core.perf.trace(name)` | `duration` 与各 `mark` |

**首个有效内容**由 `StateView`、`PagingList`、`PagingStaggeredGrid` 自动汇报，骨架屏和转圈不算；第一帧时没有任何一块在加载的页面，第一帧就是内容。自己画加载状态的页面调 `ReportPageLoad(outcome)`，加载中传 null。网页、地图这类原生内容不会自动识别，统计的是外壳。

```kotlin
val t = core.perf.trace("bind_vehicle")
t.mark("scan"); t.stop(mapOf("ok" to true))
```
最近 100 条在调试面板查看（`core.perf.records`）。进程启动时刻由宿主的 `processStartMs` 提供。
