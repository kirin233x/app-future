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
`CapabilityTest.trackerFansOutWithCommonParams`、`AppGraphTest.loginRequiredRoutesRedirectAndTrackerGetsUserId`。
