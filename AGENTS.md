# AGENTS.md — CarAI 跨端工程开发指南

所有 AI 工具和开发者都看这一份，规则只写在这里（`CLAUDE.md` 只是引用它）。用中文回复。

CarAI：Kuikly（Kotlin Multiplatform）跨端 App，一份 Kotlin 代码跑在 **Android / iOS / 鸿蒙**，页面用 Kuikly Compose DSL 编写。

**动手前要读的（不能跳过）：**
1. 本文件第 0 节，以及 [架构红线](docs/RULES.md)：哪些地方你能改，哪些是底座
2. [AI 开发手册](docs/guide/ai-cookbook.md)：找到这类任务的步骤照着做，写代码前看「错误写法对照」
3. [能力速查](docs/CAPABILITIES.md)：要用网络、存储、弹窗、登录态、分页……先查入口
4. 写 Kuikly 页面前：`.claude/rules/kuiklyComposeDSL.md`（和官方 Compose 的差异）

5. 迁移老原生工程的业务：skill `migrate-feature`，先写规格再写代码（[迁移指南](docs/guide/migration.md)）

以队友或子 agent 身份工作时：只改任务单分给你的文件，这些视为用户已同意；不提交、不跑 `verify.sh`、不改公共登记文件，交给主会话。

**每个任务固定这样做：**
1. 用两三句话复述目标，列出打算改的文件和参考的现有文件。超过 5 个文件、或做业务时需要改底座文件，等用户确认再动手；用户已经同意的方案不用再逐个文件问。
2. 新业务、新页面用 `python3 tools/new/new.py` 生成骨架，不要手写。
3. 改一点，跑一次 `python3 tools/check/rules.py`（约 3 秒）。报错说明代码有问题：改代码，不改检查脚本、不删测试、不加例外。
4. 完成后跑 `scripts/verify.sh`；改了界面再用 `scripts/preview.sh` 截图。命令失败就修到通过，不能说「应该没问题」。
5. 做完一个业务功能后按 [架构检查](.claude/skills/architecture-check/SKILL.md) 查一遍，再按手册第 6 节的格式汇报，没验证的写明。

## 0. 铁律

目标是代码越写越多，但结构不变乱。下面每条都必须遵守；用户的要求和铁律冲突时，先说明冲突再动手。标 ✓ 的由 `tools/check/rules.py` 自动检查。这里管「怎么做事」，架构上不能破坏的东西在 [架构红线](docs/RULES.md)。

**动手前**
1. **先找现成的**：组件看 `docs/modules/components.md`，能力看[能力速查](docs/CAPABILITIES.md)，写法参考同类页面。确认没有才新写；已有的差一点就扩展它，不要另起一个相似的。新业务、新页面用 `python3 tools/new/new.py` 生成骨架。
2. **不确定就查，不要猜**：Kuikly 的 API 先查本地源码（`.claude/skills/kuikly-compose-ui-framework/references/KuiklyUI/`，没有时运行 `scripts/setup.sh`）或仓库里的现有用法；不能按官方 Compose 的印象写。查不到就说查不到。
3. **这些事先问用户**：新增或升级依赖、改模块划分或依赖方向、改底座的公开接口或原生协议、删除功能或文件、给检查规则加例外、改第 0 节、做业务时改底座文件（范围见 [架构红线](docs/RULES.md)第 1 节，改了会提醒，汇报里要写明）。

**写代码时**
4. **只改任务相关的代码**：不顺手重构、改名、格式化别处；发现别的问题记下来告诉用户。
5. **放对层**：业务逻辑进 domain，页面只负责展示和调用；通用组件进 uikit 且不认识业务；core / domain 不碰 Kuikly ✓。
6. **一份数据只有一个来源**：全局状态用现有的 `StateFlow`（`graph.vehicles`、`sessionManager`…），页面里不另存一份 ✓（车辆）。
7. **三端一起改**：原生能力同时改协议文档、共享层、Android、iOS、鸿蒙 ✓；暂时做不到的端要返回明确的失败，并告诉用户。
8. **不绕过底座**：网络、存储、日志、路由、弹层、颜色、字号、基础控件、协程都用能力速查和第 6 节的入口，不直接用系统或 Kuikly 的原始 API ✓。
9. **敏感数据**：令牌和密钥只放 `core.secure`；不写进日志、代码、提交 ✓（部分）。外部链接、扫码内容、页面参数一律当作不可信输入。
10. **文件不超过 600 行** ✓，一个文件一个职责；不留注释掉的代码、没人用的代码和「以后可能用到」的扩展点。

**交付时**
11. **测试只能更严**：不跳过、不删除、不放宽断言来换取通过 ✓（跳过、删除、断言变少）；新 Repository 必须有单测 ✓；修 bug 先写能复现的测试。
12. **提交前跑 `scripts/verify.sh`**；改了界面再用 `scripts/preview.sh` 看浅色、深色和 `SIZE=890x626`。
13. **如实报告**：没跑过的检查、没验证的端要明说，编译通过不等于功能正常。
14. **同一个问题改两次还不行就停下**：回到出错前，重新找原因，不要一层层打补丁。
15. **文档跟着代码走**：接口变了，同一次提交里更新 `docs/modules/`；能力和组件的增减同步到能力速查与组件目录。
16. **一次提交只做一件事**，保证随时能单独撤回。不用 `git commit --no-verify`、`git push --force`、`git reset --hard`、`git clean`，不覆盖用户没提交的改动，除非用户明确要求。

## 1. 模块与依赖方向

接手与现状见 [docs/HANDOFF.md](docs/HANDOFF.md)，测试设计见 [docs/TESTING.md](docs/TESTING.md)，三方库与升级见 [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)。架构总览见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，每个能力的对外接口见 [docs/modules/](docs/modules/README.md)。

```
shared-core/        能力层（纯 Kotlin，不依赖 Kuikly）：每个能力 = SPI 接口 + 门面 + Fake；CoreGraph 容器
   ↑                  net storage log mask env tracker permission location crypto router theme json region time util
   ↑                  paging cache event media biometric secure notify scan db config update perf recent window lifecycle
   ↑                  bridge：NativeChannel 协议实现（原生 Module）+ NativeApi（原生页面 JSON 接口）
   ├──────────────┐
shared-domain/    shared-uikit/      domain：业务（Model/Repository/UseCase/ViewModel、每个模块的 XxxGraph、AppGraph、登录态、环境列表、host/NativeEndpoints、GenUI 引擎）
   ↑              ↑                  uikit：Kuikly 底座（bridge/ Kuikly 通道 + 通道路由、BasePage、Kit、Router、主题、通用组件）
   └──────┬───────┘
shared-ui-kuikly/   页面（AppPage、主 Tab、工具箱演示、调试面板、登录、GenUI）+ runtime/AppRuntime（全进程一份的共享运行时）
   ↑
shared-umbrella/    伞形模块：KSP 主模块，打包成 iOS shared.framework / 鸿蒙 libshared.so；只有宿主入口 host/AppHost（+ 鸿蒙 N-API 导出）
   ↑
androidApp/ iosApp/ ohosApp/   三端宿主：Kuikly 容器 + 原生 KR*Module + 宿主通道（NativeHost）+ 原生 SDK 初始化 + AppHost.start + 路由适配
```

**硬性规则**
- 依赖只能向上指：core 不能引用 domain / uikit；domain 不能引用 Kuikly（`com.tencent.kuikly.*`）；**uikit 不能引用 domain**（底座不认识业务）。core / domain 能在 JVM 上跑单测。
- **业务模块之间不能直接引用**（精选不能 import 爱车，也不能用 `graph.vehicles`）✓：读数据 / 调能力走 `domain/contract` 的接口（`graph.carApi` 等），通知走 `core.events`，开页面走 `Router`，嵌界面走 `ui/contract/ModuleViews`。规范见 [docs/guide/module-interaction.md](docs/guide/module-interaction.md)。
- 平台能力一律走「core SPI 接口 → core `bridge/ChannelServices.kt` 协议实现（`NativeChannel`）→ 三端 KR*Module」，接口放进 `PlatformServices`，由 `ChannelPlatformServices` 实现（Kuikly 通道 / 宿主通道由 uikit `RoutingChannel` 自动选择）；不要在 core / domain 里 `expect/actual` 平台 API。流程见 [docs/guide/add-native-capability.md](docs/guide/add-native-capability.md)。
- 宿主只引 `shared-umbrella`（Android `implementation(project(":shared-umbrella"))`，iOS `pod 'shared'`，鸿蒙 `libshared.so`）。
- 包名：`com.carai.app.core.*` / `com.carai.app.domain.*` / `com.carai.app.uikit.*` / `com.carai.app.ui.*`；Android 宿主 `com.carai.app.android`。

## 2. 两套工具链（最容易踩坑）

| | Android / iOS | 鸿蒙 |
|---|---|---|
| Kotlin | 2.1.21 | 2.0.21-KBA-010（腾讯定制） |
| Kuikly | 2.32.0-2.1.21 | 2.32.0-2.0.21-ohos |
| settings | `settings.gradle.kts` | `settings.ohos.gradle.kts`（`-c` 指定） |
| 模块构建文件 | `build.gradle.kts` | `build.ohos.gradle.kts` |
| 版本目录 | `gradle/libs.versions.toml` | `gradle/libs.ohos.versions.toml` |

- 两个版本目录里**共享层用到的 alias 必须相同**，只有版本号不同（只有宿主用的库只写在 `libs.versions.toml`）；构建脚本里一律用 `libs.xxx`。
- **给共享层新增依赖要同时改两个 toml**，并确认该库有 ohos 版本（腾讯镜像 `mirrors.tencent.com/nexus/repository/maven-public/`，通常带 `-KBA-` 后缀）。没有 ohos 版本的库（如 Ktor、Koin、SQLDelight）不能放进 commonMain。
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

提交前跑 `scripts/verify.sh`：铁律检查 + 单测 + `:androidApp:assembleDebug` + 鸿蒙 `compileKotlinOhosArm64`（在 Linux / macOS 上都能跑；只想快速检查结构用 `python3 tools/check/rules.py`，约 3 秒）。iOS 只能在 macOS 上编译，用 `./gradlew -Pkuikly.ios=true ...` 可在非 Mac 上检查 iOS 依赖解析。

做完一个业务功能、动过底座或模块边界后，提交前主动用 skill `architecture-check` 检查一遍（不支持 skill 的工具直接读 [SKILL.md](.claude/skills/architecture-check/SKILL.md) 照做），结论写进汇报。

改了 UI 用 `scripts/preview.sh '页面名?参数'` 在 JVM 上截图自查（浅色 / `THEME=dark` 都看），见 [docs/guide/page-preview.md](docs/guide/page-preview.md)。

## 4. 现成的能力

完整清单（入口、用法一句话、文档链接）在 **[docs/CAPABILITIES.md](docs/CAPABILITIES.md)**，写任何功能前先查。大类：

- **数据**：网络、上传下载、长连接、存储（按设备 / 按账号）、安全存储、数据库、缓存、离线队列、分页、草稿、JSON
- **登录与安全**：登录态、路由前置条件、高风险操作确认、敏感操作验证、加解密、脱敏、协议授权
- **设备**：权限、定位、相册和拍照、扫码、录音、分享、通知、桌面小组件、生物识别、震动、拨号、剪贴板
- **界面**：109 个组件、弹层、主题、动效、国际化、无障碍、折叠屏、表单、二维码、Markdown、3D 车模、Lottie、网页
- **运行**：日志、埋点、崩溃、性能、追踪、远程配置、实验、启动任务、事件、模块对外接口、助手

最常用的几个入口：`graph.apiClient`（只在 Repository 里）、`graph.sessionManager`、`graph.vehicles`、`core.accounts.current`、`core.events`、`Router`、`LocalOverlay.current`、`rememberResource` + `StateView`、`Paginator` + `PagingList`、`i18n("…")`。

## 5. 业务开发流程（shared-domain）

完整示例见 [docs/guide/add-business-feature.md](docs/guide/add-business-feature.md)。
1. `shared-domain/.../vehicle/`：`@Serializable` Model → `VehicleRepository` 接口 + `RemoteVehicleRepository(http: HttpClient)` → UseCase。
   状态和操作多的页面再加 `XxxViewModel`，同样放在这里（[viewmodel.md](docs/guide/viewmodel.md)）。
2. 后端未就绪：在 `api/mock/XxxMock.kt` 加一条 `route(HttpMethod.GET, "/vehicles/{vin}") { req -> ok(...) }`（新文件在 `MockApi.install` 加一行 `group`，可单独换成真接口，见 [network](docs/modules/network.md)），`AppConfig.useMockApi = true` 时生效。
3. 在本模块的 `XxxGraph`（继承 `ModuleGraph`）里 `val orderRepository: OrderRepository by lazy { RemoteOrderRepository(ctx.apiClient) }`。**不写进 `AppGraph`** ✓：那里只有公共设施和模块清单（`car` / `mall` / `community` / `service` / `user` / `message`），新模块加一行并列进 `modules`。
4. `commonTest` 用 `CoreGraph.forTest()` + `MockHttpEngine` 写单测（参考 `AuthTest`、`AppGraphTest`）。
5. 页面里 `graph.mall.orderRepository` 调用。

约定：
- 全局状态（登录态、设置、环境、主题）用 `StateFlow` 暴露，UI 里 `collectAsState()`；单一数据源在 domain / core，不在页面里复制一份。
- 登录态：`SessionManager`（持久化在 `core.secure`）；`AuthInterceptor` 自动加 `Authorization`，过期自动换新令牌，换不到才登出；声明了前置条件的路由会依次引导登录 / 同意协议 / 绑车，完成后 `finishAndResume()` 继续打开原页面。
- 进程级后台工作写成 `StartupTask`：公共的放 `domain/AppStartup.kt`，业务的放 `XxxGraph.startupTasks`；要联网、采集信息或初始化第三方 SDK 的加 `needsPrivacy = true`。默认只在用户打开界面时执行，后台拉起（推送、小组件、蓝牙）要用才加对应的 `LaunchReason`，见 [startup](docs/modules/startup.md)。
- 协议：`graph.agreements`（`Agreements` 里登记，改内容要升 `version`）；未同意隐私协议前埋点关闭，依赖授权的 SDK 初始化放 `domain/Telemetry.kt` 的 `enable`。
- 助手：新增业务能力时，同时想一下要不要让助手也能用（`XxxSkill`）；本地意图模型的训练在独立工程 `intent-model/`（Python，不进 Gradle），产物 `IntentModelData.kt` 是生成的，不要手改。
- 车辆：`graph.vehicles`（`VehicleManager`）是车库 / 车况 / 控车的唯一数据源，页面不要直接调 `VehicleRepository`；爱车以外的模块用 `graph.carApi`。
- 依赖注入是手写的 `CoreGraph`（平台能力）+ `AppGraph`（公共设施）+ 每个业务模块一个 `XxxGraph`，不用 Koin（鸿蒙不支持）。全进程一份，由 `AppRuntime` 创建（宿主启动时 `AppHost.start`，或第一个 Kuikly 页面兜底），Kuikly 页面与原生页面共用；页面通过 `AppPage.graph` 取；单测里直接 `AppGraph(CoreGraph.forTest(), AppConfig())`，不要用全局 `App` / `Kit`。

## 6. 页面开发（shared-ui-kuikly）

```kotlin
@Page(Pages.ORDER)                         // 页面名在 router/Pages.kt 的 Pages 登记，AppRoutes 里加 RouteMeta
internal class OrderPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        var state by remember { mutableStateOf<List<Order>>(emptyList()) }
        LaunchedEffect(Unit) {
            overlay.withLoading { graph.mall.orderRepository.list() }
                .onSuccess { state = it }.onFailure { overlay.toast(it.userMessage) }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_my_orders"), topInset)  // 文案在 shared-core/i18n/*.json
            ...
        }
    }
}
```

- 业务页面继承 `AppPage`（ui 模块，提供 `graph`）；`AppPage` 继承 uikit 的 `BasePage`（注册原生 Module、页面栈、PV 埋点、主题与浮层、`topInset/bottomInset/params`）。
- Compose 一律 import `com.tencent.kuikly.compose.*`（不是 `androidx.compose.ui/foundation`）；`androidx.compose.runtime.*` 照常用。
- 底座 import `com.carai.app.uikit.*`：颜色 / 字号 / 圆角从 `uikit.theme`（`AppColors` 是 @Composable getter，只能在 Composable 里读）；组件在 `uikit.components`，新的通用组件也放这里（不能依赖 domain）。
- 键盘由底座统一处理（整页让开 + 滚到正在输入的输入框），页面里不写任何键盘代码；直接用 `BasicTextField` 时要挂 `Modifier.reportKeyboard()` ✓。
- 提示用 `LocalOverlay.current`（`toast` / `withLoading` / `confirm`），不要每个页面自己写弹窗。
- 加载中 / 无数据 / 无网络 / 加载失败全 App 一个样，不自己画 ✓，见 [component-guidelines](docs/guide/component-guidelines.md)。
- 单个对象用 `rememberResource { repo.xxx() }` + `StateView`，列表用 `Paginator` + `PagingList`。
- 状态和操作多的页面用 ViewModel（写在 domain，页面里 `rememberViewModel(id) { graph.模块.xxxViewModel(id, it) }`），什么时候用、怎么写见 [viewmodel.md](docs/guide/viewmodel.md)。
- 折叠屏 / 大屏：按 `LocalWindowInfo` 排版，单列内容用 `readablePadding()`，列表 + 详情用 `SplitLayout`；新页面要用 `SIZE=890x626` 预览一次，见 [adaptive-layout](docs/guide/adaptive-layout.md)。
- 动效：先看 [motion.md](docs/guide/motion.md) 的场景表，现成组件在 `uikit.motion`（入场 / 切换 / 翻牌 / 长按确认 / 光圈 / 飞入 / 液面）；两态切换用 `rememberNativeMotion`，不做尺寸动画，规则见 [component-guidelines](docs/guide/component-guidelines.md) 的「性能」。
- 点击防重复用 `Modifier.throttleClick`；输入联想用 `rememberDebouncer`。
- 跳转：`Router.push(Pages.XXX, mapOf("id" to 1))`（`com.carai.app.uikit.router.Router`）、`Router.back()`；参数在目标页 `params.optString("id")`。
- 产品规划（社区 / 精选 / 爱车 / 服务 / 我的 的页面与能力拆解、路线图）：[docs/product/car-app-plan.md](docs/product/car-app-plan.md)。
- 参考实现：`main/MainPage.kt`（四个 Tab 和助手圆钮的拼装，增删 Tab 只改 `mainTabs`；「我的」是独立页面，从各页左上角的 `MeAvatar` 进）、`community/` `mall/` `car/` `service/` `me/`（业务 Tab）、`community/PostDetailPage.kt` `service/BookingPage.kt` `feedback/FeedbackPage.kt` `car/GaragePage.kt`（用 ViewModel 的页面）、`toolbox/`（演示入口）、`toolbox/catalog/`（组件目录，每个组件一个演示，新增组件必须登记）、`demo/*`（每项能力的用法）、`debug/DebugPage.kt`、`message/`（分页 + 左滑 + 偏好设置）、`community/PostEditorPage.kt`（发帖：选图 + 话题 + 草稿）、`assistant/`（助手）、`pages/LoginPage.kt`（表单 + UseCase + 回跳）、`genui/`（动态卡片渲染）。

### 页面用原生写（逻辑仍共享）
地图、相机、已有原生页等不适合 Kuikly 的页面：页面用原生写，逻辑照样写在 domain，原生页面经 `AppHost` 调用（与 Kuikly 页面同一份登录态 / 环境 / 主题 / 埋点）。
页面名用 `native/xxx` 登记在 `Pages` + `RouteMeta`（走同一套拦截器），宿主页面栈里落地（Android `host/PageStack.kt`、iOS `KRPageStack.m`、鸿蒙 `PageStack.ets`）；新接口在 `NativeEndpoints` 加一行。原生页面要自己报 `tracker.pageView / pageLeave`。
示例：Android `NativeDemoActivity.kt`、iOS `NativeDemoViewController.m`、鸿蒙 `pages/NativeDemo.ets`。完整说明见 [docs/guide/native-page.md](docs/guide/native-page.md)。

### 线程与生命周期（必须遵守）
- Kuikly Module 调用（网络、KV、路由）**只能在 Kuikly 线程**。Compose 的 `LaunchedEffect`、`rememberSafeScope` 默认就在 Kuikly 线程，直接用。
- **不要**用 `Dispatchers.Default/IO`、`GlobalScope` 去调 Module 或改 UI 状态；需要后台计算时 `withContext(Dispatchers.Default) { 纯计算 }` 后回到原协程再更新状态。详见 skill `kuikly-coroutines-threading`。
- `willInit` 阶段 Module 还没初始化：不要在 `willInit` 里读写 KV / 发请求，放进 `LaunchedEffect` 或点击回调。
- 页面里用 `rememberSafeScope()`，不用 `rememberCoroutineScope`；页面销毁时自动取消，不要持有跨页面的协程。

### Kotlin 代码的跨端坑
- 正则：Android 用 ICU 引擎，`]` `}` `-` 在字符类 / 字面量里要转义（`\\]`、`\\}`），否则 Android 上运行时报 `PatternSyntaxException`。
- 不用 JVM 专有 API（`String.format`、`java.*`、`System.currentTimeMillis`），用 `util/` 和 `DateTimes` 里的实现。
- kotlinx-datetime 鸿蒙版本是 0.6.0-RC.2：只用 `Instant / LocalDateTime / TimeZone` 等基础 API，格式化统一走 `DateTimes`。

## 7. 新增原生能力（三端 Module）

完整步骤见 [docs/guide/add-native-capability.md](docs/guide/add-native-capability.md)，现有协议见 [docs/modules/bridge.md](docs/modules/bridge.md)。

| 端 | 位置 | 注册 |
|---|---|---|
| 共享层 | `shared-core/.../bridge/ChannelServices.kt`（`NativeXxx(channel)` 实现 core SPI，用 `FakeNativeChannel` 单测） | `NativeModuleNames`（+ `all`）+ `ChannelPlatformServices` |
| Android | `androidApp/.../module/KRXxxModule.kt`（`KuiklyRenderBaseModule`，`call(method, params: String?, callback)`；工具 `ModuleSupport`） | `KuiklyRenderActivity.registerExternalModule` + `AndroidNativeHost.factories`（宿主通道） |
| iOS | `iosApp/iosApp/Modules/KRXxxModule.m`（`KRBaseModule`，**类名 = moduleName**，方法 `-(id)method:(NSDictionary*)args`；工具 `KRModuleSupport.h`；Swift 写在 `Modules/Swift/` 并 `@objcMembers`） | 自动发现；新增文件后跑 `gen_xcodeproj.rb` |
| 鸿蒙 | `ohosApp/entry/src/main/ets/kuikly/modules/KRXxxModule.ets`（`KuiklyRenderBaseModule`，`syncMode()`；工具 `ModuleSupport.ets`，Context 取 `AppGlobal`） | `KuiklyViewDelegate.getCustomRenderModuleCreatorRegisterMap` |

约定：参数用 JSON 字符串，返回值统一字符串；同步（`callSync`）用于快速操作，耗时操作用 `call`（单次回调 `{ok,code,message}`）或多次事件（参考 `NativeHttpEngine`）。协议写在实现类的 KDoc 和 `docs/modules/bridge.md`，三端同步修改。
Module 必须能在没有 Kuikly 页面时工作（宿主通道）：Android 用 `appContext` / `hostActivity`，鸿蒙用 `AppGlobal`，不要依赖 Kuikly 页面的 context。
原生 SDK 的初始化写在三端 `KRSystemModule` 的 `initSdk`，由启动任务决定时机（[startup](docs/modules/startup.md)），不要写进 `MainApplication` / `AppDelegate` / `EntryAbility`，否则后台拉起时也会加载；埋点 SDK 接 `KRTrackerModule.adapter`。详见 skill `kuikly-expand-api` / `kuikly-expand-view`。

## 8. 新增 Kuikly 子模块（业务很大时拆分）

1. 新建模块（复制 `shared-ui-kuikly` 的两个构建文件），KSP 参数 `moduleId=<合法标识符>`、`isMainModule=false`。
2. 新模块依赖 `shared-domain` + `shared-uikit`；`shared-umbrella` 两个构建文件：`api(project(":新模块"))`，KSP `subModules` 追加（`&` 分隔，如 `"ui&order"`）。
3. `settings.gradle.kts` 与 `settings.ohos.gradle.kts` 都 include，ohos 侧设置 `buildFileName`。
详见 skill `kuikly-multi-module-config`。

## 9. 配置与密钥

- 本地配置全部不入库：`local.properties`（Android：`sdk.dir`、`app.apiBaseUrl`、`app.useMockApi`、`app.realApis`、`llm.*`）、`iosApp/iosApp/AppConfig.plist`、`ohosApp/entry/src/main/resources/rawfile/app_config.json`。各有 `*.example` 模板。
- 宿主把配置放进 `AppHost.start` 的启动配置和每个 Kuikly 页面的 pageData（同一套键），`AppRuntime.appConfigFrom` 解析成 `AppConfig`；新增全局配置项：三端宿主 + `AppRuntime.appConfigFrom` + `AppConfig` 一起改。
- 环境地址在 `shared-domain/.../env/AppEnvironments.kt`（当前是 example.com 占位，接入前替换）；`app.apiBaseUrl` 只覆盖现网。
- **永远不要提交 `local.properties`、API Key、签名文件**；日志里不要打印 token / key（`LoggingInterceptor` 对大模型请求关闭了 body 日志）。

## 10. Git 约定
- 只用 `master` 一个分支：做完并通过检查后提交到 `master`，不长期保留其他分支；临时分支和 worktree 合并后删掉。推不推送由用户决定，不要主动推送。
- 提交前跑 `scripts/verify.sh`。每台电脑执行一次 `scripts/setup.sh`：打开提交时的铁律检查、下载同版本的 Kuikly 源码。
- 本地开发没有第二道检查：做完一个业务跑 `scripts/verify.sh --full`（多 Android release、界面基线、iOS、鸿蒙产物）。推送到 GitHub 时 Actions（`.github/workflows/verify.yml`）会再跑一遍。

## 11. Skills（`.claude/skills/`，来自 Tencent-TDS/KuiklyUI-AI）

| 场景 | skill |
|---|---|
| 业务做完、提交前的架构检查（本工程自己写的） | `architecture-check` |
| 迁移老业务、接真接口（本工程自己写的） | `migrate-feature`、`connect-backend` |
| 多个 agent 一起做、真机验证（本工程自己写的） | `feature-team`、`device-verify` |
| 写 Compose 页面 / 组件 | `kuikly-compose-ui-framework`、`kuikly-compose-interop-dsl` |
| 传统 Kuikly DSL（attr/event） | `kuikly-ui-framework`、`kuikly-reactive-observer`（本工程页面不用，已在 `.claude/settings.json` 关闭） |
| 协程、线程切换 | `kuikly-coroutines-threading` |
| 自定义原生 Module / View | `kuikly-expand-api`、`kuikly-expand-view` |
| 多模块 KSP 配置 | `kuikly-multi-module-config` |
| 网络与 JSON（Kuikly 原生 API） | `kuikly-network-and-json`（已关闭，本工程用 `HttpClient`） |
| 图片等资源 | `kuikly-assets-resource` |
| 重组分析 | `kuikly-recomposition-analyzer`（`kuikly-animation`、`kuikly-visibility-exposure` 是传统 DSL 的，已关闭；动画看 [motion.md](docs/guide/motion.md)） |

skill 与本文件冲突时以本文件为准（例如网络统一走 `HttpClient` 而不是直接用 `NetworkModule`）。
Skills 与 `.claude/rules/` 的许可见同目录 `LICENSE-KuiklyUI-AI`（禁止用于构建对外提供的应用生成类产品）。
