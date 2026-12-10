# CLAUDE.md — CarAI 跨端工程开发指南

Kuikly（Kotlin Multiplatform）跨端 App：一份 Kotlin 代码跑在 **Android / iOS / 鸿蒙**，页面用 Kuikly Compose DSL 编写。
写代码前先读完本文件；写 Kuikly UI 前读 `.claude/rules/kuiklyComposeDSL.mdc`（Kuikly Compose 与官方 Compose 的差异）。

## 1. 模块与依赖方向

```
shared-core/        基建（纯 Kotlin，不依赖 Kuikly）：网络、JSON、KV、日志、日期、工具、平台 SPI
   ↑
shared-domain/      业务域（纯 Kotlin）：Model、Repository、UseCase、登录态、设置、AppGraph（DI）、GenUI 引擎
   ↑
shared-ui-kuikly/   Kuikly 页面与组件；platform/ 里是 Kuikly 版平台实现（网络=NetworkModule，KV=原生 MMKV，日志=KLog）
   ↑
shared-umbrella/    伞形模块：KSP 主模块，打包成 iOS shared.framework / 鸿蒙 libshared.so；没有业务代码
   ↑
androidApp/ iosApp/ ohosApp/   三端宿主：Kuikly 容器 + 原生 Module（MMKV 等）+ 原生 SDK 初始化 + 路由适配
```

**硬性规则**
- 依赖只能向上指：core 不能引用 domain，domain 不能引用 Kuikly（`com.tencent.kuikly.*`）。这样 core / domain 能在 JVM 上跑单测。
- 平台能力通过 `shared-core/platform/PlatformServices`（SPI）注入，不要在 core / domain 里 `expect/actual` 平台 API；确需平台代码时优先加到 `PlatformServices` 并由 `shared-ui-kuikly/platform/KuiklyPlatformServices` 实现。
- 宿主只引 `shared-umbrella`（Android `implementation(project(":shared-umbrella"))`，iOS `pod 'shared'`，鸿蒙 `libshared.so`）。
- 包名：`com.carai.app.core.*` / `com.carai.app.domain.*` / `com.carai.app.ui.*`；Android 宿主 `com.carai.app.android`。

## 2. 两套工具链（最容易踩坑）

| | Android / iOS | 鸿蒙 |
|---|---|---|
| Kotlin | 2.1.21 | 2.0.21-KBA-010（腾讯定制） |
| Kuikly | 2.32.0-2.1.21 | 2.32.0-2.0.21-ohos |
| settings | `settings.gradle.kts` | `settings.ohos.gradle.kts`（`-c` 指定） |
| 模块构建文件 | `build.gradle.kts` | `build.ohos.gradle.kts` |
| 版本目录 | `gradle/libs.versions.toml` | `gradle/libs.ohos.versions.toml` |

- 两个版本目录的 **alias 必须完全相同**，只有版本号不同；构建脚本里一律用 `libs.xxx`。
- **新增依赖要同时改两个 toml**，并确认该库有 ohos 版本（腾讯镜像 `mirrors.tencent.com/nexus/repository/maven-public/`，通常带 `-KBA-` 后缀）。没有 ohos 版本的库（如 Ktor、Koin、SQLDelight）不能放进 commonMain。
- 修改模块构建逻辑时 `build.gradle.kts` 与 `build.ohos.gradle.kts` 一起改。
- 不要加 buildSrc / convention plugin（两套 Kotlin 插件版本会冲突）。
- Kuikly 版本三端必须一致：toml 里的 kuikly、`iosApp/Podfile` 的 `OpenKuiklyIOSRender`、`ohosApp/entry/oh-package.json5` 的 `@kuikly-open/render`。

## 3. 构建与验证命令

```bash
# 单测（JVM，几秒，改 core/domain 后必须跑）
./gradlew :shared-core:jvmTest :shared-domain:jvmTest

# Android
./gradlew :androidApp:assembleDebug        # 或 installDebug

# 鸿蒙：只编译 Kotlin（无需鸿蒙 SDK，验证代码能过 ohos 编译）
./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64
# 鸿蒙：出 libshared.so 并拷到 ohosApp（需 OHOS_SDK_HOME）
./ohosApp/build_shared.sh

# iOS（macOS）：首次 / 改了 podspec 后
./gradlew :shared-umbrella:generateDummyFramework && (cd iosApp && pod install)
# 新增 / 删除 iosApp 下的 .m 文件后重新生成工程
ruby iosApp/scripts/gen_xcodeproj.rb && (cd iosApp && pod install)
```

提交前至少跑：单测 + `:androidApp:assembleDebug` + 鸿蒙 `compileKotlinOhosArm64`（三者在 Linux 上都能跑）。iOS 只能在 macOS 上编译，用 `./gradlew -Pkuikly.ios=true ...` 可在非 Mac 上检查 iOS 依赖解析。

## 4. 基建 API 速查（shared-core）

| 能力 | 入口 | 说明 |
|---|---|---|
| 网络 | `HttpClient` (`net/`) | suspend；`get/post/put/delete<T>` 返回 `AppResult<T>`；拦截器链（Headers / Auth / Logging / Retry）；`ApiEnvelope<T>.unwrap()` 处理 `{code,message,data}` |
| 错误 | `AppResult` / `AppError` (`result/`) | 不抛业务异常；`AppError.userMessage` 给 UI 展示；`appCatching {}` 包裹可能抛异常的代码 |
| JSON | `AppJson` (`json/`) | 全局统一 Json 配置（忽略未知字段、宽松）；`jsonBody(obj)` 生成请求体 |
| KV | `KeyValueStore` (`kv/`) | 原生 MMKV；`by kv.boolean("key")` 属性委托、`getObject/putObject` 存对象；按 `KvIds` 分实例 |
| 日志 | `Log` / `Logger("Tag")` (`log/`) | 输出到 Logcat / NSLog / hilog；不要用 `println` |
| 时间 | `AppClock` / `DateTimes` (`time/`) | 注入 `AppClock`，不要直接 `Clock.System.now()`；`DateTimes.format/parse/relative/formatDuration` |
| 工具 | `util/` | `maskPhone`、`ellipsize`、`Double.format(2)`、`withThousands`、`Validators`、`Ids.uuid()`、`Codec.base64/hex`、`Debouncer/Throttler` |
| 测试 | `MockHttpEngine`、`InMemoryKeyValueStore`、`FixedClock`、`CoreGraph.forTest()` | 单测不依赖任何平台 |

## 5. 业务开发流程（shared-domain）

新增一个业务（例：车辆列表）：
1. `shared-domain/.../vehicle/`：`@Serializable` Model → `VehicleRepository` 接口 + `RemoteVehicleRepository(http: HttpClient)` → `GetVehiclesUseCase`。
2. 后端未就绪：在 `api/MockApi.kt` 加一条 `on(HttpMethod.GET, "/vehicles") { ... }`，`AppConfig.useMockApi = true` 时生效。
3. 在 `AppGraph` 里 `val vehicleRepository by lazy { RemoteVehicleRepository(apiClient) }`。
4. `commonTest` 用 `CoreGraph.forTest()` + `MockHttpEngine` 写单测（参考 `AuthTest`）。
5. 页面里 `graph.vehicleRepository` 调用。

约定：
- 全局状态（登录态、设置）用 `StateFlow` 暴露，UI 里 `collectAsState()`；单一数据源在 domain，不在页面里复制一份。
- 登录态：`SessionManager`（持久化在 `KvIds.SESSION`）；`AuthInterceptor` 自动加 `Authorization`，收到 401 自动登出。
- 依赖注入是手写的 `AppGraph`（不用 Koin，鸿蒙不支持）。页面通过 `BasePage.graph` 取；单测里直接 `AppGraph(CoreGraph.forTest(), AppConfig())`，不要用全局 `App`。

## 6. 页面开发（shared-ui-kuikly）

```kotlin
@Page(Pages.ORDER)                         // 页面名在 router/Router.kt 的 Pages 里登记
internal class OrderPage : BasePage() {
    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        var state by remember { mutableStateOf<List<Order>>(emptyList()) }
        LaunchedEffect(Unit) { graph.orderRepository.list().onSuccess { state = it } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("订单", topInset)
            ...
        }
    }
}
```

- 所有页面继承 `BasePage`（负责初始化 AppGraph、注册自定义 Module、登记页面栈、提供 `topInset/bottomInset/params`）。
- Compose 一律 import `com.tencent.kuikly.compose.*`（不是 `androidx.compose.ui/foundation`）；`androidx.compose.runtime.*` 照常用。
- 颜色 / 字号 / 圆角从 `theme/AppTheme.kt` 取；通用组件在 `components/`（`AppTopBar`、`AppCard`、`AppButton`、`AppTextField`、`InfoRow`），新组件也放这里。
- 跳转：`Router.open(Pages.XXX, mapOf("id" to 1))`、`Router.back()`；参数在目标页 `params.optString("id")`。
- 参考实现：`pages/HomePage.kt`（各项基建用法）、`pages/LoginPage.kt`（表单 + UseCase）、`genui/`（复杂页面 + 状态管理）。

### 线程与生命周期（必须遵守）
- Kuikly Module 调用（网络、KV、路由）**只能在 Kuikly 线程**。Compose 的 `LaunchedEffect`、`rememberCoroutineScope` 默认就在 Kuikly 线程，直接用。
- **不要**用 `Dispatchers.Default/IO`、`GlobalScope` 去调 Module 或改 UI 状态；需要后台计算时 `withContext(Dispatchers.Default) { 纯计算 }` 后回到原协程再更新状态。详见 skill `kuikly-coroutines-threading`。
- `willInit` 阶段 Module 还没初始化：不要在 `willInit` 里读写 KV / 发请求，放进 `LaunchedEffect` 或点击回调。
- 页面销毁时 `rememberCoroutineScope` 会自动取消；不要持有跨页面的协程。

### Kotlin 代码的跨端坑
- 正则：Android 用 ICU 引擎，`]` `}` `-` 在字符类 / 字面量里要转义（`\\]`、`\\}`），否则 Android 上运行时报 `PatternSyntaxException`。
- 不用 JVM 专有 API（`String.format`、`java.*`、`System.currentTimeMillis`），用 `util/` 和 `DateTimes` 里的实现。
- kotlinx-datetime 鸿蒙版本是 0.6.0-RC.2：只用 `Instant / LocalDateTime / TimeZone` 等基础 API，格式化统一走 `DateTimes`。

## 7. 新增原生能力（三端 Module）

共享层调原生（例：扫码、定位、原生 SDK）= Kuikly 自定义 Module，三端都要实现。参考现成的 KV Module：

| 端 | 文件 | 注册 |
|---|---|---|
| 共享层 | `shared-ui-kuikly/.../platform/KuiklyKeyValueStore.kt`（`KvModule : Module`） | `BasePage.createExternalModules()` |
| Android | `androidApp/.../module/KRKVModule.kt`（`KuiklyRenderBaseModule`，`call(method, params: String?, callback)`） | `KuiklyRenderActivity.registerExternalModule` |
| iOS | `iosApp/iosApp/Modules/KRKVModule.m`（`KRBaseModule`，**类名 = moduleName**，方法 `-(id)method:(NSDictionary*)args`） | 自动发现；新增 .m 后跑 `gen_xcodeproj.rb` |
| 鸿蒙 | `ohosApp/entry/src/main/ets/kuikly/modules/KRKVModule.ets`（`KuiklyRenderBaseModule`，`syncMode()`） | `KuiklyViewDelegate.getCustomRenderModuleCreatorRegisterMap` |

约定：参数用 JSON 字符串，返回值统一字符串；同步调用（`syncToNativeMethod`）用于快速操作，耗时操作用 `asyncToNativeMethod` + 回调并包成 suspend（参考 `KuiklyHttpEngine`）。协议写在共享层 Module 的 KDoc 里，三端同步修改。
原生 SDK 的初始化放宿主：Android `MainApplication`、iOS `AppDelegate`、鸿蒙 `EntryAbility`。详见 skill `kuikly-expand-api` / `kuikly-expand-view`。

## 8. 新增 Kuikly 子模块（业务很大时拆分）

1. 新建模块（复制 `shared-ui-kuikly` 的两个构建文件），KSP 参数 `moduleId=<合法标识符>`、`isMainModule=false`。
2. `shared-umbrella` 两个构建文件：`api(project(":新模块"))`，KSP `subModules` 追加（`&` 分隔，如 `"ui&order"`）。
3. `settings.gradle.kts` 与 `settings.ohos.gradle.kts` 都 include，ohos 侧设置 `buildFileName`。
详见 skill `kuikly-multi-module-config`。

## 9. 配置与密钥

- 本地配置全部不入库：`local.properties`（Android：`sdk.dir`、`app.apiBaseUrl`、`app.useMockApi`、`llm.*`）、`iosApp/iosApp/AppConfig.plist`、`ohosApp/entry/src/main/resources/rawfile/app_config.json`。各有 `*.example` 模板。
- 宿主把配置放进每个页面的 pageData，`BasePage` 解析成 `AppConfig`；新增全局配置项：三端宿主 + `BasePage.appConfigFrom` + `AppConfig` 一起改。
- **永远不要提交 `local.properties`、API Key、签名文件**；日志里不要打印 token / key（`LoggingInterceptor` 对大模型请求关闭了 body 日志）。

## 10. Git 约定
- 不直接改 `main`，在分支上开发后提 PR。
- 提交前跑第 3 节的验证命令。

## 11. Skills（`.claude/skills/`，来自 Tencent-TDS/KuiklyUI-AI）

| 场景 | skill |
|---|---|
| 写 Compose 页面 / 组件 | `kuikly-compose-ui-framework`、`kuikly-compose-interop-dsl` |
| 传统 Kuikly DSL（attr/event） | `kuikly-ui-framework`、`kuikly-reactive-observer` |
| 协程、线程切换 | `kuikly-coroutines-threading` |
| 自定义原生 Module / View | `kuikly-expand-api`、`kuikly-expand-view` |
| 多模块 KSP 配置 | `kuikly-multi-module-config` |
| 网络与 JSON（Kuikly 原生 API；本工程优先用 `HttpClient`） | `kuikly-network-and-json` |
| 图片等资源 | `kuikly-assets-resource` |
| 动画 / 曝光 / 重组分析 | `kuikly-animation`、`kuikly-visibility-exposure`、`kuikly-recomposition-analyzer` |

skill 与本文件冲突时以本文件为准（例如网络统一走 `HttpClient` 而不是直接用 `NetworkModule`）。
Skills 与 `.claude/rules/` 的许可见同目录 `LICENSE-KuiklyUI-AI`（禁止用于构建对外提供的应用生成类产品）。
