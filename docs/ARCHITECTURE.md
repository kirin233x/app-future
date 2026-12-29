# CarAI 跨端底座 · 架构说明

> 一份 Kotlin 代码跑 Android / iOS / 鸿蒙。底座提供「通道 + 能力」，业务只写 `shared-domain`（逻辑）和 `shared-ui-kuikly`（页面）。

## 1. 分层

```
┌──────────────────────────────────────────────────────────────────────────┐
│ shared-ui-kuikly   业务页面（@Page）：Tab 主页、登录、GenUI、能力演示、调试面板     │
│                    AppPage = BasePage + 路由表；runtime/AppRuntime 共享运行时    │
├───────────────────────────────────┬──────────────────────────────────────┤
│ shared-domain   业务域（纯 Kotlin）  │ shared-uikit   底座 UI 层（Kuikly）        │
│ Model Repository UseCase ViewModel │ bridge/  Kuikly 通道 + 通道路由             │
│ SessionManager / Settings          │ page/    BasePage、Kit 全局入口           │
│ 环境列表 / 路由前置条件 / AppGraph        │ router/  Router 门面                     │
│                                    │ theme/   深浅色调色板                     │
│                                    │ components/ TabBar 日期 城市 Toast…       │
├───────────────────────────────────┴──────────────────────────────────────┤
│ shared-core   能力层（纯 Kotlin，可在 JVM 单测）                                │
│ net  storage  log  mask  env  tracker  router  permission  location        │
│ crypto  json  theme  region  time  util  result  platform(SPI)  CoreGraph  │
│ secure  notify  scan  db  config  update  perf  media  cache  offline …     │
│ bridge  NativeChannel 协议实现（原生 Module）+ NativeApi（原生页面接口）        │
├──────────────────────────────────────────────────────────────────────────┤
│ 三端宿主  androidApp / iosApp / ohosApp                                      │
│ Kuikly 容器 + 原生 Module 实现（OkHttp / Alamofire / 鸿蒙 http、MMKV、定位…）   │
└──────────────────────────────────────────────────────────────────────────┘
               shared-umbrella：伞形模块，打包成 shared.framework / libshared.so
```

页面的状态放在哪、什么时候用 ViewModel 和 UseCase，见 [guide/viewmodel.md](guide/viewmodel.md)。

**依赖方向只能向下**：
- `shared-core` 不依赖任何人，也不依赖 Kuikly → 全部能力可在 JVM 上单测。
- `shared-domain` 只依赖 core（不能 import `com.tencent.kuikly.*`）。
- `shared-uikit` 只依赖 core（不认识业务），所以底座可以直接拿去给别的 App 用。
- `shared-ui-kuikly` 依赖 domain + uikit。
- 宿主只依赖 `shared-umbrella`。

## 2. 一项能力的三层结构

每项平台能力都是同一个套路，以「定位」为例：

| 层 | 位置 | 内容 |
|---|---|---|
| 接口（SPI） | `core/location/Location.kt` → `LocationProvider` | 只描述「能做什么」，纯 Kotlin |
| 门面 | `core/location/Location.kt` → `LocationService` | 业务调用的 API：权限 → 定位 → 坐标转换 → 错误归一化，返回 `AppResult` |
| 协议实现 | `core/bridge/ChannelServices.kt` → `NativeLocationProvider(channel)` | 把 SPI 实现成 `NativeChannel` 调用（`KRLocationModule.current`） |
| 原生 | `KRLocationModule`（Android `.kt` / iOS `.m` / 鸿蒙 `.ets`） | 调系统 API |
| 测试替身 | `FakeLocationProvider` | 单测 / 预览用 |

调用链：

```
页面 ─► graph.core.location.current()            (core 门面，纯 Kotlin)
          └► LocationProvider.current()            (SPI)
               └► NativeLocationProvider           (core 协议实现)
                    └► RoutingChannel               (uikit：按线程选通道)
                         ├ Kuikly 通道：ChannelModule → Kuikly toNative
                         └ 宿主通道：NativeHost.call（原生页面 / 无 Kuikly 页面时）
                              └► KRLocationModule  (Android / iOS / 鸿蒙原生，两条通道同一个类)
```

`PlatformServices`（`core/platform/Platform.kt`）把所有 SPI 汇总成一个接口，
生产实现是 `ChannelPlatformServices(RoutingChannel)`（由 `uikit/bridge/KuiklyPlatformServices.kt` 的 `kuiklyPlatformServices()` 组装），单测实现是 `CoreGraph.forTest()`；协议可用 `FakeNativeChannel` 单测。

## 3. 能力清单

| 能力 | 门面（业务用） | SPI | 原生实现（Android / iOS / 鸿蒙） | 文档 |
|---|---|---|---|---|
| 网络 | `HttpClient`（GET/POST/PUT/DELETE/上传/下载） | `HttpEngine` | OkHttp / Alamofire / `@kit.NetworkKit` http | [network](modules/network.md) |
| 键值存储 | `KeyValueStore`（按设备 `core.kv(id)`、按账号 `core.accounts.current`） | `KeyValueStoreFactory` | MMKV ×3 | [storage](modules/storage.md) |
| 文件 | `FileSystem`（`core.files`） | 同左 | java.io / NSFileManager / fileIo | [storage](modules/storage.md) |
| 日志 | `Log` / `Logger` | `LogSink` | Logcat / NSLog / hilog（经 KLog） | [log](modules/log.md) |
| 脱敏 | `Masker` | — | 纯 Kotlin | [mask](modules/mask.md) |
| 环境 | `EnvironmentManager`（`graph.env`） | — | 纯 Kotlin + KV | [env](modules/env.md) |
| 埋点 | `Tracker`（`core.tracker`） | `TrackerProvider` | 宿主 `TrackerAdapter`（预留 SDK 接入点） | [tracker](modules/tracker.md) |
| 路由 | `Router` / `AppRouter` | `Navigator` | `KRSystemModule.navigate` → 宿主 PageStack | [router](modules/router.md) |
| 权限 | `PermissionManager`（`core.permissions`） | `PermissionService` | ActivityCompat / AVFoundation 等 / abilityAccessCtrl | [permission](modules/permission.md) |
| 定位 | `LocationService`（`core.location`） | `LocationProvider` | LocationManager / CoreLocation / geoLocationManager | [location](modules/location.md) |
| 加解密 | `Crypto`（`core.crypto`）、`Digest` | `CipherService` | javax.crypto / CryptoKit+CommonCrypto / cryptoFramework | [crypto](modules/crypto.md) |
| JSON | `AppJson` + `JsonExt` | — | kotlinx.serialization | [json](modules/json.md) |
| 主题 | `ThemeManager`（`core.theme`）+ `AppColors` | `SystemService` | 状态栏 API ×3 | [theme](modules/theme.md) |
| 系统 | `SystemService`（`core.system`）：状态栏、剪贴板、拨号、震动、外链、网络类型、常亮 / 防截屏 / 亮度 / 方向 | 同左 | Intent / UIApplication / Want 等 | [bridge](modules/bridge.md) |
| 图片和视频选择 | `MediaService`（`core.media`） | `MediaPicker` | 系统照片选择器 + 相机，图片原生压缩 | [media](modules/media.md) |
| 敏感操作验证 | `SensitiveVerifier`（`graph.verifier`，domain） | `DeviceKeyService` | Android Keystore / 安全隔区 / HUKS | [verify](modules/verify.md) |
| 引导 / 红点 | `BadgeTree`（`graph.badges`）、`SeenRecords`（`core.seen`） | — | — | [guide](modules/guide.md) |
| 开屏 / 弹窗 | `PromotionCenter`（`graph.promotions`，domain） | — | — | [promotion](modules/promotion.md) |
| 桌面小组件 | `core.homeWidgets`，车况由 `VehicleWidget`（domain）更新 | `HomeWidgetService` | AppWidget / WidgetKit / 服务卡片 | [widget](modules/widget.md) |
| 分享 | `ShareManager`（`core.share`），面板 `overlay.share` | `ShareService` | 系统分享面板 + 各渠道 `ShareAdapter` | [share](modules/share.md) |
| 录音与播放 | `AudioRecorder` / `AudioPlayer`（`core.recorder` / `core.player`） | `AudioEngine` | 系统录音机和播放器 | [audio](modules/audio.md) |
| 生物识别 | `BiometricAuth`（`core.biometric`） | `BiometricService` | androidx.biometric / LocalAuthentication / userAuth | [biometric](modules/biometric.md) |
| 安全存储 | `SecureStore`（`core.secure`） | 同左 | Keystore / Keychain / Asset Store | [secure](modules/secure.md) |
| 通知与推送 | `Notifications`（`core.notifications`） | `NotificationService` | NotificationManager + `PushAdapter` / UserNotifications + APNs / NotificationKit + PushKit | [notify](modules/notify.md) |
| 扫码 | `ScanService`（`core.scanner`） | `CodeScanner` | zxing / AVFoundation / ScanKit | [scan](modules/scan.md) |
| 长连接 | `SocketClient`（`graph.socket`） | `SocketEngine` | OkHttp / NSURLSession / NetworkKit | [socket](modules/socket.md) |
| 数据库 | `Database`（`core.database()`） | `SqlEngine` | SQLite / SQLite / relationalStore | [database](modules/database.md) |
| 远程配置 / 升级 | `RemoteConfig`、`UpdateChecker`（`graph.remoteConfig` / `updates`） | — | 纯 Kotlin + KV | [config](modules/config.md) |
| 启动任务编排 | `Startup`（`core.startup`）+ `StartupTask` | — | 纯 Kotlin；宿主调 `AppHost.launch(原因)` | [startup](modules/startup.md) |
| 性能监控 | `PerfMonitor`（`core.perf`） | — | 纯 Kotlin，宿主提供进程启动时刻 | [perf](modules/perf.md) |
| 草稿 / 最近使用 | `DraftBox`（`core.drafts`）、`RecentList`（`core.recent()`） | — | 纯 Kotlin + KV | [storage](modules/storage.md) |
| 分页 | `Paginator`（`core.paging`）+ `PagingList` | `PageSource` | 纯 Kotlin | [paging](modules/paging.md) |
| 缓存 | `CacheStore`（`core.cache`） | — | 纯 Kotlin + KV | [cache](modules/cache.md) |
| 事件 | `EventBus`（`core.events`） | — | 纯 Kotlin | [event](modules/event.md) |
| 地理 / 导航 | `Geo`、`MapNavigation` | — | 纯 Kotlin + `system.openUrl` | [location](modules/location.md) |
| 工具 | 节流 / 防抖 / 日期 / 校验 / 格式化（`Formats`）/ 轮询（`poll`） | — | 纯 Kotlin | [util](modules/util.md) |
| 组件 | TabBar / 日期 / 城市 / Toast / Dialog / Loading / ActionSheet；Banner / 宫格 / Tab 翻页 / 分页列表 / 控车按钮 / 电量环 / 标签 / 价格 / 九宫格… | — | Kuikly Compose | [components](modules/components.md) |
| 桥接协议 | 每个原生 Module 的方法与参数 | — | — | [bridge](modules/bridge.md) |
| 原生页面接口 | `AppHost.call / subscribe`（JSON） | — | 三端原生页面调用 | [native-api](modules/native-api.md) |

## 4. 依赖容器：CoreGraph、AppGraph 与各模块的 XxxGraph

```kotlin
// 底座（shared-core），AppRuntime 启动时安装到 Kit.core
class CoreGraph(platform: PlatformServices) {
    val files; val memoryLog; val fileLog; fun kv(id); fun httpClient(config, interceptors)
    val router; val tracker; val permissions; val location; val crypto; val theme; val system
}

// App（shared-domain）：公共设施 + 业务模块清单，AppRuntime 启动时安装到 App.graph
class AppGraph(val core: CoreGraph, val config: AppConfig) {
    val env            // 环境管理
    val sessionManager // 登录态
    val apiClient      // 业务 HttpClient：baseUrl 跟随环境，带 公共头 / Token / 日志 / 重试
    val authRepository; val login; val logout ...
    val car; val mall; val community; val service; val user; val message   // 业务模块
    val carApi; val messageApi ...                                         // 模块对外接口
}

// 一个业务模块：自己的 Repository / UseCase / ViewModel，以及接到助手、网页、离线队列、后台的能力
class CommunityGraph(ctx: ModuleContext, messageApi: MessageApi, browsingApi: BrowsingApi) : ModuleGraph() {
    val communityRepository; val toggleLike; fun postDetailViewModel(id, scope)
    override val skills; override val offlineHandlers
}
```

- 页面里：`graph.community.xxx`（业务），`graph.xxx`（公共设施），`graph.core.xxx` 或 `Kit.core.xxx`（底座）。
- 单测里：`AppGraph(CoreGraph.forTest(...), AppConfig())`，不碰全局对象。
- `AppGraph` 只负责组装。有自己状态和规则的公共逻辑单独成类，如埋点、崩溃与隐私授权在 `Telemetry`；只是转一道手的不拆。
- 不用 Koin 等 DI 框架：鸿蒙工具链不支持，手写容器零反射、启动快。
- **后台只初始化需要的**：`AppHost.start` 之后由拉起进程的入口调 `AppHost.launch(原因)`，见 [启动任务编排](modules/startup.md)。
- **全进程一份**：宿主在 App 启动时调 `AppHost.start`（→ `AppRuntime.start`）创建；Kuikly 页面先打开时由 `AppPage` 兜底创建。原生页面和 Kuikly 页面共用，见 [逻辑跨端、页面原生](guide/native-page.md)。

## 5. 页面生命周期（BasePage / AppPage）

| 时机 | BasePage（底座）做的事 | AppPage（业务）做的事 |
|---|---|---|
| `willInit` | 页面入栈，标记 Kuikly 线程 | `onSetup()`：`AppRuntime` 未启动时兜底创建 `CoreGraph` + `AppGraph`，注册路由表 |
| `setContent` | 包裹 `AppTheme`（深浅色）+ `OverlayHost`（Toast / Dialog / Loading） | — |
| 首帧 | `onReady()` | 调 `graph.onAppStart()`：路由前置条件规则（登录 / 协议 / 绑车）；用户同意隐私协议后才开启埋点、同步 userId |
| `pageDidAppear` | 重新成为栈顶，自动上报 `page_view` | — |
| `pageDidDisappear` | 自动上报 `page_leave`（带停留时长） | — |
| `createExternalModules` | 注册全部原生 Module（`NativeModules.create()`，通用 `ChannelModule`） | — |

**注意**：`willInit` 时原生 Module 还没初始化，不能读写 KV / 发请求；放到 `LaunchedEffect` 或点击回调。

## 6. 线程模型

- Kuikly 页面里的 Module 调用都在 Kuikly 线程（Compose 的 `LaunchedEffect` / `rememberSafeScope` 默认就是），走 Kuikly 通道。
- 原生页面调共享逻辑在**主线程**：共享层协程跑在 `HostDispatcher`（宿主 `runOnMain`），平台能力走宿主通道。`RoutingChannel` 按当前线程自动选择。
- 共享可变状态（KV 缓存、监听列表、路由表、埋点公共参数…）都是写时复制，两条线程同时访问是安全的；全局状态是 `StateFlow`，Kuikly 收集方会自动切回 Kuikly 线程。
- 改共享状态用原子操作：`_state.update { }`、`getAndUpdate`、`compareAndSet`。不写「先读、判断、再赋值」，两条线程会同时通过判断。
- **异步结果写回全局状态前，确认还是发起时的那次登录**：开始时记 `session.loginId`，结束时不同就丢弃，后续步骤也不再请求。同一账号退出再登录也算换了登录。写法见 `VehicleManager.ifSameLogin`。
- 同步调用（KV、文件、加解密）：原生立即返回字符串。
- 异步调用（网络、权限、定位、埋点、系统）：原生回调 JSON 字符串；Android / iOS 回调统一切主线程，Kuikly 再派发回 Kuikly 线程。
- 鸿蒙：`syncMode() = true` 的 Module 支持同步调用；`false` 的在 UI 线程执行（窗口、弹窗类 API 必须如此）。

## 7. 扩展指南

- [模块依赖、三方库与升级](DEPENDENCIES.md)、[测试设计](TESTING.md)、[本地开发交接](HANDOFF.md)
- [新增一项原生能力](guide/add-native-capability.md)（例：扫码、蓝牙）
- [业务模块之间怎么交互](guide/module-interaction.md)（接口、事件、路由、界面插槽；自动检查）
- [新增一个业务模块](guide/add-business-feature.md)（例：车辆列表）
- [逻辑跨端、页面原生](guide/native-page.md)（原生页面调用共享逻辑）
- 拆分 Kuikly 子模块：见 AGENTS.md 第 8 节

## 8. 设计取舍

| 决策 | 原因 |
|---|---|
| shared-core 不再拆成多个 Gradle 模块，按包分能力 | 每个 KMP 模块要维护两套构建文件（Android/iOS 与鸿蒙）并为每个 target 编译，拆十几个模块会显著拖慢构建；包级隔离 + 接口约束已足够。真要独立发布某项能力时，按包整体搬出即可 |
| 网络走自定义 KRHttpModule，而不是 Kuikly 自带 NetworkModule | 自带模块只有 GET/POST、无上传下载进度；自定义后三端可分别用 OkHttp / Alamofire / 鸿蒙 http，并支持取消 |
| 摘要（MD5/SHA/HMAC）纯 Kotlin，对称 / 非对称加密走原生 | 摘要算法简单、无平台差异，纯 Kotlin 可单测；AES/RSA 用系统实现更安全、更快 |
| 坐标系转换在共享层 | 三端原生统一返回 WGS84，GCJ-02 / BD-09 转换只写一份 |
| 埋点只定义通道，不绑定 SDK | `Tracker` 支持多通道，原生侧 `TrackerAdapter` 是唯一接入点，换 SDK 不改共享层 |
| 原生页面走 JSON 接口（`AppHost.call`），不导出 Kotlin 类型 | ObjC / ArkTS 都能直接用，鸿蒙也只能经 N-API 传字符串；接口集中登记在 `NativeEndpoints`，不会把内部类型暴露给宿主。Android 宿主是 Kotlin，可直接用 `AppRuntime.graph` |
| 平台能力协议实现放 core，Kuikly / 宿主两条通道共用 | 原生页面不用 Kuikly 页面也能用全部能力，且协议只写一份、能在 JVM 单测 |
| 城市数据内置省市两级 | 体积小、离线可用；需要完整三级时实现 `RegionDataSource` 从接口或 assets 加载 |
