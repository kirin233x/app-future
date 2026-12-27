# 性能监控 `core.perf`

## 职责
采集耗时并经埋点上报（事件名 `perf_*`，用户未同意隐私协议时不上报）。掉帧、卡死、内存由原生 APM SDK 采集更准，这里不做；真机上怎么测见 [性能数据](../perf/README.md)。

| 事件 | 来源 | 参数 |
|---|---|---|
| `perf_startup` | 进程启动 → 第一个 Kuikly 页面的首帧，每次启动一条 | `duration` |
| `perf_startup_task` | 超过 100 毫秒的启动任务（[startup](startup.md)） | `duration` `task` |
| `perf_page` | 页面创建 → 首帧，BasePage 自动 | `duration` `page` |
| `perf_content` | 页面创建 → 首个有效内容，BasePage 自动 | `duration` `page` `result`：`content` / `empty` / `error` / `left`（没出内容就离开）/ `blank`（一帧都没画就离开，白屏） `bridge_calls` `bridge_sync_ms`：这段时间调用原生的次数、同步调用占用的时间，不含界面绘制指令 |
| `perf_interactive` | 出内容后连续两帧间隔不超过 50 毫秒；空页面也算，失败和离开不算 | `duration` `page` |
| `perf_image` | 页面上的图片，离开页面或每满 50 张汇总一条，`AppImage` 自动汇报 | `duration`（平均耗时）`page` `loaded` `fast`（80 毫秒内出来，基本是命中缓存）`failed` `offline`（没网时失败的）`max_ms` `max_kb`（最大一张）`peak_kb`（同时显示的合计峰值，按解码尺寸估算） |
| `perf_prefetch` | 提前下载的封面，每 30 张一条，见 [paging](paging.md) | `loaded` `used` `failed` |
| `perf_trace` | 抽样上报的操作追踪，见 [trace](trace.md) | `trace_id` `name` `duration` `status` `spans` |
| `perf_http` | 超过 3 秒或 5xx 的请求 | `duration` `api`（去掉了参数和 id）`status` |
| 自定义 | `core.perf.trace(name)` | `duration` 与各 `mark` |

**首个有效内容**由 `StateView`、`PagingList`、`PagingStaggeredGrid` 自动汇报，骨架屏和转圈不算；第一帧时没有任何一块在加载的页面，第一帧就是内容。自己画加载状态的页面调 `ReportPageLoad(outcome)`，加载中传 null。网页、地图这类原生内容不会自动识别，统计的是外壳。

```kotlin
val t = core.perf.trace("bind_vehicle")
t.mark("scan"); t.stop(mapOf("ok" to true))
```
最近 100 条在调试面板查看（`core.perf.records`）。进程启动时刻由宿主的 `processStartMs` 提供。
