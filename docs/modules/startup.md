# 启动任务编排 `core.startup`

## 职责
决定进程启动后**先做什么、后做什么、什么情况下不做**。点图标打开时按阶段执行，不拖慢首页；被推送、小组件、蓝牙在后台拉起时，只初始化用得到的部分。

## 入口
- 登记任务：公共的写在 `domain/AppStartup.kt`，业务模块的写在自己的 `XxxGraph.startupTasks`，和页面有关的写在 `ui/runtime/AppRuntime.kt`。
- 告诉共享层为什么被拉起：宿主调 `AppHost.launch("normal")`，谁拉起进程谁调用。

## 两步启动
| 步骤 | 谁调用 | 执行什么 |
|---|---|---|
| 1. 进程创建 | Android `MainApplication`、iOS `AppDelegate`、鸿蒙 `EntryAbility` → `AppHost.start` | 只有 `PROCESS` 阶段的任务（崩溃监控、系统状态）。这时还不知道为什么被拉起 |
| 2. 说明原因 | 拉起进程的那个入口 → `AppHost.launch(原因)` | 这个原因需要的任务，以及它们依赖的 |

`launch` 可以重复调：蓝牙先在后台拉起、用户后来打开界面，会再调一次 `launch("normal")`，补上没执行过的。

| 原因 | 在哪里调用 | 现状 |
|---|---|---|
| `normal` | Android 第一个界面创建时（`HostRuntime`）、iOS `SceneDelegate`、鸿蒙 `EntryAbility.onCreate` | 已接 |
| `push` | 推送 SDK 的后台消息回调里 | 接推送 SDK 时加，见 [notify](notify.md) |
| `widget` | Android 小组件定时刷新时（`VehicleWidgetProvider`）；iOS、鸿蒙的小组件不启动 App | 已接，见 [widget](widget.md) |
| `bluetooth` | 系统因为蓝牙连接拉起 App 的回调里（Android 前台服务 / iOS `launchOptions` 里有蓝牙恢复标识） | 还没做蓝牙钥匙，做的时候在这里调 |

## 阶段
| 阶段 | 什么时候 | 放什么 |
|---|---|---|
| `PROCESS` | 进程一创建，任何原因都执行 | 崩溃监控这类必不可少的 |
| `BEFORE_PAGE` | 首页创建之前，同步执行 | 没有它首页画不出来的。会直接拖慢打开速度，不能联网，现在一个都没有 |
| `AFTER_PAGE` | 首页第一帧画完之后 | 推送登记、远程配置、长连接、活动配置 |
| `IDLE` | 再过 3 秒，一个接一个执行 | 预热网页内核、下载开屏图片、清理临时文件 |

后台拉起时没有界面，后三个阶段都立即执行。首帧通知由 `BasePage` 发出，8 秒内没等到也会继续。

## 写一个任务
```kotlin
StartupTask("web_engine", StartupStage.IDLE, needsPrivacy = true) { core.system.initSdk(NativeSdks.WEB_ENGINE) }

// 蓝牙拉起时也要执行；它依赖的 key_store 会自动带上，不用给 key_store 也加蓝牙
StartupTask("ble_unlock", StartupStage.AFTER_PAGE, setOf(LaunchReason.NORMAL, LaunchReason.BLUETOOTH), after = setOf("key_store")) { scope ->
    scope.launch { unlocker.run() }      // 一直运行的工作放进 scope
}
```
| 参数 | 说明 |
|---|---|
| `reasons` | 默认只在用户打开界面时执行。**加后台原因要慎重**：每加一个，后台拉起就慢一点、多耗一点电 |
| `after` | 依赖的任务名。依赖没执行完就等，依赖失败就跳过并记录 |
| `needsPrivacy` | 联网、采集信息、初始化第三方 SDK 都要 true，用户同意隐私协议后才执行 |

重名、依赖不存在、循环依赖、依赖更晚的阶段，都会在启动时直接报错。

## 接入原生 SDK
SDK 不要在 `MainApplication` / `AppDelegate` / `EntryAbility` 里直接初始化，否则后台拉起时也会加载。
1. `NativeSdks` 加一个 id。
2. 三端 `KRSystemModule` 的 `initSdk` 加一个分支，写怎么初始化；没有这个 SDK 的端返回 `unsupported`。
3. 写一个启动任务决定什么时候初始化。例子：`web_engine`（预热网页内核）。

例外：崩溃 SDK 和 MMKV 必须最早初始化，留在宿主入口。

## 后台拉起要注意
- 任务里不能假设有界面：不弹窗、不跳转。
- `graph.xxx` 都是用到才创建（`by lazy`），任务没碰到的模块不会初始化；不要在 `init { }` 里做事，启动代码里也不要访问 `graph.assistant` 这种会创建全部模块的对象。
- 系统给后台的时间很短（一般 10～30 秒），先做最要紧的。

## 查看耗时
调试面板 → 启动任务：每个任务的开始时间、耗时、结果。超过 100 毫秒的会上报 `perf_startup_task`（[perf](perf.md)）。

## 测试
`StartupTest`（阶段、依赖、失败、隐私）、`AppStartupTest`（蓝牙拉起不联网、不注册推送、不加载网页内核；助手技能用到才创建）。新任务加了后台原因时，在 `AppStartupTest` 里更新对应的断言。
