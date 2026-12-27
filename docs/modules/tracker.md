# 打点上报 `core.tracker`

## 职责
统一埋点门面：事件规范、公共参数、用户 ID、多通道分发。**只定义通道，不绑定具体 SDK**：
接入灯塔 / 神策 / Firebase 等，只需实现原生侧的 `TrackerAdapter`，共享层与业务代码不变。

## 入口
`graph.core.tracker`（或 `Kit.core.tracker`）。

## 对外接口

### Tracker
| 方法 | 说明 |
|---|---|
| `track(name, params = {}, type = CUSTOM)` | 自定义事件；事件名建议 `[a-z][a-z0-9_]{0,63}`（不规范只告警） |
| `click(elementId, params)` | 点击 |
| `exposure(elementId, params)` | 曝光 |
| `pageView(page, params)` / `pageLeave(page, durationMs)` | **BasePage 自动上报**，一般不用手动调 |
| `setUserId(id?)` | 登录 / 登出时 AppGraph 自动同步 |
| `putCommonParams(map)` | 公共参数（平台、系统版本、App 版本、环境已自动设置） |
| `flush()` | 立即上报 |
| `enabled` | 总开关（如用户未同意隐私协议时关闭） |
| `addProvider(p)` / `removeProvider(name)` | 增删通道 |

### 内容曝光（uikit）
`tracker.exposure(..)` 只负责发。「用户真的看到了」由 `rememberExposure` 判断：露出不少于一半、连续 1 秒（`ExposureRule` 可改），同一个 id 只算一次，凑够 20 条或 3 秒后一起给出。
```kotlin
val exposure = rememberExposure(feed) { ids -> graph.core.tracker.exposure("post", mapOf("ids" to ids.joinToString(","))) }
PostCard(post, Modifier.exposure(exposure, post.id, bottomInset))   // bottomInset：底部被导航栏盖住的高度
```
- id 用内容 id，不用列表下标。第一个参数变了（换账号、换数据源）重新开始算；页面关掉再打开也重新算。
- 切到后台、被新页面盖住、切走 Tab、有弹窗 / 面板 / 大图 / 开屏 / 加载遮罩时暂停，回来重新计时。
- 识别不了的遮挡：页面里自己叠的悬浮按钮、系统弹窗（权限、分享面板）、分屏时别的 App、画中画。前一种用 `enabled = false` 告诉它。
- 已接：社区三个列表（`post`）、精选轮播（`mall_banner`）。`Banner` 用 `itemModifier` 接。

### TrackerProvider（通道 SPI）
```kotlin
interface TrackerProvider {
    val name: String
    fun track(event: TrackEvent)
    fun setUserId(userId: String?) {}
    fun setCommonParams(params: Map<String, Any?>) {}
    fun flush() {}
}
```
`TrackEvent(name, type: TrackType, params, timeMillis)`，`TrackType`：CUSTOM / CLICK / EXPOSURE / PAGE_VIEW / PAGE_LEAVE。

内置通道：
| 通道 | 说明 |
|---|---|
| `NativeTrackerProvider`（uikit） | 转发到原生 `KRTrackerModule` → 宿主 `TrackerAdapter`（默认实现只打日志） |
| `LogTrackerProvider` | 调试包打印日志 |
| `MemoryTrackerProvider` | 内存保留最近事件（调试面板、单测断言） |

自建 HTTP 批量上报：实现一个 `TrackerProvider`，在内部攒批后用 `core.httpClient(...)` POST 到 `env.current.value.trackerUrl`，再 `core.tracker.addProvider(...)`。

## 接入统计 SDK（原生侧）
| 端 | 接口 | 设置位置 |
|---|---|---|
| Android | `interface TrackerAdapter`（`module/KRTrackerModule.kt`） | `MainApplication`：`KRTrackerModule.adapter = XxxAdapter()` |
| iOS | `@protocol KRTrackerAdapter`（`Modules/KRTrackerModule.h`） | `AppDelegate`：`KRTrackerModule.adapter = [XxxAdapter new];` |
| 鸿蒙 | `interface TrackerAdapter`（`modules/KRTrackerModule.ets`） | `EntryAbility`：`KRTrackerModule.adapter = new XxxAdapter()` |

## 用法示例
```kotlin
graph.core.tracker.click("home_unlock_btn", mapOf("vin" to vin))
graph.core.tracker.track("order_pay", mapOf("amount" to 99, "channel" to "wx"))
```
查看事件：「我的 → 调试面板 → 埋点」。

## 测试
`CapabilityTest.trackerFansOutWithCommonParams`、`AppGraphTest.loginRequiredRoutesRedirectAndTrackerGetsUserId`；曝光：`ExposureTest`（比例、时长、去重、批量），`PagePreviewTest.onlyPostsTheUserStoppedAtAreExposed`（真实首页：滑过、大图遮挡、切 Tab）。
