# CarAI 跨端底座 · 架构说明

> 一份 Kotlin 代码跑 Android / iOS / 鸿蒙。底座提供「通道 + 能力」，业务只写 `shared-domain`（逻辑）和 `shared-ui-kuikly`（页面）。

## 1. 分层

```
┌──────────────────────────────────────────────────────────────────────────┐
│ shared-ui-kuikly   业务页面（@Page）：Tab 主页、登录、GenUI、能力演示、调试面板     │
│                    AppPage = BasePage + 安装 AppGraph + 路由表                  │
├───────────────────────────────────┬──────────────────────────────────────┤
│ shared-domain   业务域（纯 Kotlin）  │ shared-uikit   底座 UI 层（Kuikly）        │
│ Model / Repository / UseCase       │ bridge/  原生能力桥接（8 个 Module）        │
│ SessionManager / Settings          │ page/    BasePage、Kit 全局入口           │
│ 环境列表 / 登录拦截 / AppGraph        │ router/  Router 门面                     │
│                                    │ theme/   深浅色调色板                     │
│                                    │ components/ TabBar 日期 城市 Toast…       │
├───────────────────────────────────┴──────────────────────────────────────┤
│ shared-core   能力层（纯 Kotlin，可在 JVM 单测）                                │
│ net  storage  log  mask  env  tracker  router  permission  location        │
│ crypto  json  theme  region  time  util  result  platform(SPI)  CoreGraph  │
├──────────────────────────────────────────────────────────────────────────┤
│ 三端宿主  androidApp / iosApp / ohosApp                                      │
│ Kuikly 容器 + 原生 Module 实现（OkHttp / Alamofire / 鸿蒙 http、MMKV、定位…）   │
└──────────────────────────────────────────────────────────────────────────┘
               shared-umbrella：伞形模块，打包成 shared.framework / libshared.so
```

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
| 桥接 | `uikit/bridge/LocationBridge.kt` → `NativeLocationProvider` + `LocationModule` | 把 SPI 实现成 Kuikly Module 调用 |
| 原生 | `KRLocationModule`（Android `.kt` / iOS `.m` / 鸿蒙 `.ets`） | 调系统 API |
| 测试替身 | `FakeLocationProvider` | 单测 / 预览用 |

调用链：

```
页面 ─► graph.core.location.current()            (core 门面，纯 Kotlin)
          └► LocationProvider.current()            (SPI)
               └► NativeLocationProvider           (uikit 桥接)
                    └► LocationModule.call("current", json)   (Kuikly Module)
                         └► KRLocationModule       (Android / iOS / 鸿蒙原生)
```

`PlatformServices`（`core/platform/Platform.kt`）把所有 SPI 汇总成一个接口，
生产实现是 `uikit/bridge/KuiklyPlatformServices`，单测实现是 `CoreGraph.forTest()`。

## 3. 能力清单

| 能力 | 门面（业务用） | SPI | 原生实现（Android / iOS / 鸿蒙） | 文档 |
|---|---|---|---|---|
| 网络 | `HttpClient`（GET/POST/PUT/DELETE/上传/下载） | `HttpEngine` | OkHttp / Alamofire / `@kit.NetworkKit` http | [network](modules/network.md) |
| 键值存储 | `KeyValueStore`（`core.kv(id)`） | `KeyValueStoreFactory` | MMKV ×3 | [storage](modules/storage.md) |
| 文件 | `FileSystem`（`core.files`） | 同左 | java.io / NSFileManager / fileIo | [storage](modules/storage.md) |
| 日志 | `Log` / `Logger` | `LogSink` | Logcat / NSLog / hilog（经 KLog） | [log](modules/log.md) |
| 脱敏 | `Masker` | — | 纯 Kotlin | [mask](modules/mask.md) |
| 环境 | `EnvironmentManager`（`graph.env`） | — | 纯 Kotlin + KV | [env](modules/env.md) |
| 埋点 | `Tracker`（`core.tracker`） | `TrackerProvider` | 宿主 `TrackerAdapter`（预留 SDK 接入点） | [tracker](modules/tracker.md) |
| 路由 | `Router` / `AppRouter` | `Navigator` | Kuikly RouterModule + 宿主 RouterAdapter | [router](modules/router.md) |
| 权限 | `PermissionManager`（`core.permissions`） | `PermissionService` | ActivityCompat / AVFoundation 等 / abilityAccessCtrl | [permission](modules/permission.md) |
| 定位 | `LocationService`（`core.location`） | `LocationProvider` | LocationManager / CoreLocation / geoLocationManager | [location](modules/location.md) |
| 加解密 | `Crypto`（`core.crypto`）、`Digest` | `CipherService` | javax.crypto / CryptoKit+CommonCrypto / cryptoFramework | [crypto](modules/crypto.md) |
| JSON | `AppJson` + `JsonExt` | — | kotlinx.serialization | [json](modules/json.md) |
| 主题 | `ThemeManager`（`core.theme`）+ `AppColors` | `SystemService` | 状态栏 API ×3 | [theme](modules/theme.md) |
| 工具 | 节流 / 防抖 / 日期 / 校验 / 格式化 | — | 纯 Kotlin | [util](modules/util.md) |
| 组件 | TabBar / 日期 / 城市 / Toast / Dialog / Loading | — | Kuikly Compose | [components](modules/components.md) |
| 桥接协议 | 8 个原生 Module 的方法与参数 | — | — | [bridge](modules/bridge.md) |

## 4. 两个容器：CoreGraph 与 AppGraph

```kotlin
// 底座（shared-core），BasePage 首次创建时安装到 Kit.core
class CoreGraph(platform: PlatformServices) {
    val files; val memoryLog; fun kv(id); fun httpClient(config, interceptors)
    val router; val tracker; val permissions; val location; val crypto; val theme; val system
}

// 业务（shared-domain），AppPage 首次创建时安装到 App.graph
class AppGraph(val core: CoreGraph, val config: AppConfig) {
    val env            // 环境管理
    val sessionManager // 登录态
    val apiClient      // 业务 HttpClient：baseUrl 跟随环境，带 公共头 / Token / 日志 / 重试
    val authRepository; val login; val logout ...
}
```

- 页面里：`graph.xxx`（业务），`graph.core.xxx` 或 `Kit.core.xxx`（底座）。
- 单测里：`AppGraph(CoreGraph.forTest(...), AppConfig())`，不碰全局对象。
- 不用 Koin 等 DI 框架：鸿蒙工具链不支持，手写容器零反射、启动快。

## 5. 页面生命周期（BasePage / AppPage）

| 时机 | BasePage（底座）做的事 | AppPage（业务）做的事 |
|---|---|---|
| `willInit` | 页面入栈；首次创建 `CoreGraph` → `Kit.install` | `onSetup()`：首次创建 `AppGraph` → `App.install`，注册路由表 |
| `setContent` | 包裹 `AppTheme`（深浅色）+ `OverlayHost`（Toast / Dialog / Loading） | — |
| 首帧 | `onReady()` | 调 `graph.onAppStart()`：登录拦截器、埋点公共参数、userId 同步 |
| `pageDidAppear` | 重新成为栈顶，自动上报 `page_view` | — |
| `pageDidDisappear` | 自动上报 `page_leave`（带停留时长） | — |
| `createExternalModules` | 注册全部原生 Module（`NativeModules.create()`） | — |

**注意**：`willInit` 时原生 Module 还没初始化，不能读写 KV / 发请求；放到 `LaunchedEffect` 或点击回调。

## 6. 线程模型

- Kotlin 侧所有 Module 调用都在 Kuikly 线程（Compose 的 `LaunchedEffect` / `rememberCoroutineScope` 默认就是）。
- 同步调用（KV、文件、加解密）：原生立即返回字符串。
- 异步调用（网络、权限、定位、埋点、系统）：原生回调 JSON 字符串；Android / iOS 回调统一切主线程，Kuikly 再派发回 Kuikly 线程。
- 鸿蒙：`syncMode() = true` 的 Module 支持同步调用；`false` 的在 UI 线程执行（窗口、弹窗类 API 必须如此）。

## 7. 扩展指南

- [新增一项原生能力](guide/add-native-capability.md)（例：扫码、蓝牙）
- [新增一个业务模块](guide/add-business-feature.md)（例：车辆列表）
- 拆分 Kuikly 子模块：见 CLAUDE.md 第 8 节

## 8. 设计取舍

| 决策 | 原因 |
|---|---|
| shared-core 不再拆成多个 Gradle 模块，按包分能力 | 每个 KMP 模块要维护两套构建文件（Android/iOS 与鸿蒙）并为每个 target 编译，拆十几个模块会显著拖慢构建；包级隔离 + 接口约束已足够。真要独立发布某项能力时，按包整体搬出即可 |
| 网络走自定义 KRHttpModule，而不是 Kuikly 自带 NetworkModule | 自带模块只有 GET/POST、无上传下载进度；自定义后三端可分别用 OkHttp / Alamofire / 鸿蒙 http，并支持取消 |
| 摘要（MD5/SHA/HMAC）纯 Kotlin，对称 / 非对称加密走原生 | 摘要算法简单、无平台差异，纯 Kotlin 可单测；AES/RSA 用系统实现更安全、更快 |
| 坐标系转换在共享层 | 三端原生统一返回 WGS84，GCJ-02 / BD-09 转换只写一份 |
| 埋点只定义通道，不绑定 SDK | `Tracker` 支持多通道，原生侧 `TrackerAdapter` 是唯一接入点，换 SDK 不改共享层 |
| 城市数据内置省市两级 | 体积小、离线可用；需要完整三级时实现 `RegionDataSource` 从接口或 assets 加载 |
