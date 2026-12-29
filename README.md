# CarAI —— Kuikly 跨端 App 框架

一份 Kotlin 代码跑 **Android / iOS / 鸿蒙**：页面用 [Kuikly](https://github.com/Tencent-TDS/KuiklyUI) Compose DSL 编写。
工程底座提供 App 常用能力（路由、日志、存储、网络、脱敏、环境切换、埋点、权限、定位、加解密、主题、国际化、离线、崩溃监控、推送、扫码、数据库、长连接、远程配置、分享、录音、桌面小组件、启动任务编排、JSON 等）和[通用组件](docs/modules/components.md)，
业务只需在这些通道上构建。也支持「逻辑跨端、页面原生」：原生页面通过 `AppHost` 调用同一份共享逻辑。内置一个「AI 入口 + 生成式 UI」车控助手作为复杂页面示例。

- **用 AI 开发先看：[怎么带着 AI 开发](docs/guide/working-with-ai.md)**
- **第一次接手先看：[本地开发交接](docs/HANDOFF.md)**（环境、日常流程、常见问题、现状与占位）
- 测试设计：[docs/TESTING.md](docs/TESTING.md) · 模块依赖与版本：[docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)
- 开发规范：[AGENTS.md](AGENTS.md) · 架构红线：[docs/RULES.md](docs/RULES.md) · 能力速查：[docs/CAPABILITIES.md](docs/CAPABILITIES.md)
- 架构说明：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- 模块接口文档：[docs/modules/](docs/modules/README.md)
- 产品规划：[车控 App 页面与能力拆解](docs/product/car-app-plan.md) · [底座差距盘点](docs/product/foundation-gap.md)
- 扩展指南：[新增原生能力](docs/guide/add-native-capability.md) · [新增业务](docs/guide/add-business-feature.md) · [模块之间怎么交互](docs/guide/module-interaction.md) · [什么时候用 ViewModel](docs/guide/viewmodel.md) · [原生页面调共享逻辑](docs/guide/native-page.md) · [车模规范](docs/guide/car-model-spec.md)
- Kuikly 开发 skills：`.claude/skills/`

## 工程结构

```
shared-core/        能力层（纯 Kotlin）：每个能力的 SPI 接口 + 门面 + Fake，CoreGraph 容器
shared-domain/      业务域（纯 Kotlin）：AppGraph + 每个业务模块的 XxxGraph、登录态、环境列表、Repository / UseCase / ViewModel、MockApi、助手、GenUI 引擎
shared-uikit/       Kuikly 底座：Kuikly 通道（bridge/）、BasePage、路由门面、深浅色主题、通用组件
shared-ui-kuikly/   页面：主 Tab、工具箱（每项能力的演示）、调试面板、登录、GenUI
shared-umbrella/    伞形导出模块：iOS shared.framework / 鸿蒙 libshared.so；宿主入口 AppHost
androidApp/ iosApp/ ohosApp/   三端宿主：原生 KR*Module + 宿主通道 + 页面栈与 Deep Link + 配置注入 + 原生页面示例
```

| 能力 | 共享层入口 | Android | iOS | 鸿蒙 |
|---|---|---|---|---|
| 网络（GET/POST/上传/断点续传/流式） | `HttpClient` | OkHttp 4.12 | Alamofire 5.9 | NetworkKit http |
| KV 存储 | `KeyValueStore` | MMKV 2.4.3 | MMKV 2.4.3 | @tencent/mmkv 2.4.3 |
| 文件 | `FileSystem` | java.io | NSFileManager | CoreFileKit fileIo |
| 存储占用统计与清理 | `StorageManager` | java.io / Glide | NSFileManager / SDWebImage | fileIo |
| 日志（控制台 + 文件） | `Log` | Logcat | NSLog | hilog |
| 埋点 | `Tracker` | `TrackerAdapter` | `KRTrackerAdapter` | `TrackerAdapter` |
| 权限 | `PermissionManager` | 运行时权限 | AVFoundation / CoreLocation / Photos / UserNotifications | abilityAccessCtrl |
| 定位 | `LocationService` | LocationManager | CoreLocation | LocationKit |
| 加解密 | `Crypto` / `Digest` | javax.crypto | CryptoKit / CommonCrypto / SecKey | CryptoArchitectureKit |
| 系统（拨号 / 震动 / 外链 / 网络类型） | `SystemService` | Intent / ConnectivityManager | UIApplication / Network | call / vibrator / connection |
| 分享（系统面板 + 渠道接入点） | `ShareManager` | Intent + `ShareAdapter` | UIActivityViewController + 渠道接入点 | systemShare + `ShareAdapter` |
| 录音与播放 | `AudioRecorder` / `AudioPlayer` | MediaRecorder / MediaPlayer | AVFoundation | MediaKit |
| 桌面小组件 | `core.homeWidgets` | AppWidget | WidgetKit | 服务卡片 |
| 图片与视频选择（相册 / 拍摄） | `MediaService` | Photo Picker / 相机 Intent | PHPicker / UIImagePickerController | PhotoViewPicker / cameraPicker |
| 生物识别 | `BiometricAuth` | androidx.biometric | LocalAuthentication | UserAuthenticationKit |
| 设备密钥（敏感操作签名） | `DeviceKeyService` | Keystore | 安全隔区 | HUKS |
| 安全存储 | `SecureStore` | Keystore | Keychain | Asset Store |
| 通知与推送 | `Notifications` | NotificationManager + 推送 SDK 接入点 | UserNotifications / APNs | NotificationKit / PushKit |
| 扫码 | `ScanService` | zxing | AVFoundation | ScanKit |
| 长连接 | `SocketClient` | OkHttp | NSURLSession | NetworkKit |
| 数据库 | `Database` | SQLite | SQLite | relationalStore |
| 崩溃捕获 | `CrashReporter` | UncaughtExceptionHandler | NSSetUncaughtExceptionHandler | errorManager |
| 脱敏 / 环境 / 路由 / 主题 / JSON / 节流防抖 / 分页 / 缓存 / 事件 / 轮询 / 地图导航 / 远程配置 / 升级检查 / 性能 / 草稿 / 启动任务编排 / 开屏与弹窗 | 纯 Kotlin | ✓ | ✓ | ✓ |

App 启动后底部四个 Tab：**社区 / 精选 / 爱车 / 服务**，右侧圆钮是助手，左上角头像进「我的」。「我的 → 开发工具箱」里有全部组件的可搜索演示、每项能力的演示和调试面板（切环境仅 debug 包，看日志 / 埋点 / 崩溃记录）。

## 快速开始

单元测试（只需 JDK 17 或 21）：

```bash
./gradlew :shared-core:jvmTest :shared-domain:jvmTest
```

### Android

环境：Android Studio（Ladybug 或更新）、JDK 17+、Android SDK 34。

1. `cp local.properties.example local.properties`，填写 `sdk.dir`（Android Studio 打开工程时也会自动生成）。接口地址和大模型配置可选。
2. Android Studio 打开仓库根目录，运行 `androidApp`；或 `./gradlew :androidApp:installDebug`。
3. 启动后进入主页；登录用 Mock 验证码 `123456`。

### iOS（需要 macOS + Xcode 15+ + CocoaPods）

```bash
./gradlew :shared-umbrella:generateDummyFramework   # 生成占位 framework，pod install 需要
cd iosApp && pod install                            # 生成 iosApp.xcworkspace（含 MMKV、Alamofire、SDWebImage）
open iosApp.xcworkspace                             # 打开 workspace，不是 xcodeproj
```

Xcode 选 `iosApp` scheme 运行，编译时会自动调用 `./gradlew :shared-umbrella:syncFramework` 编 Kotlin framework（首次较慢）。

- 配置：`iosApp/iosApp/AppConfig.example.plist` 复制为 `AppConfig.plist` 并填写（已 gitignore，可选）。
- 新增 / 删除 .m / .swift 文件后：`ruby iosApp/scripts/gen_xcodeproj.rb && (cd iosApp && pod install)`（需 `gem install xcodeproj`）。
- 真机运行需在 Signing & Capabilities 里选 Team。日志：Xcode 控制台搜 `[CarAI]`。

### 鸿蒙 HarmonyOS（需要 DevEco Studio 5.0+）

鸿蒙使用腾讯定制的 Kotlin `2.0.21-KBA-010`，与 Android/iOS 的 Kotlin 2.1.21 不能混在一次构建里，所以单独一套 Gradle 文件
（`settings.ohos.gradle.kts` + 各模块 `build.ohos.gradle.kts` + `gradle/libs.ohos.versions.toml`），源码是同一份。

1. 设置鸿蒙 SDK 路径（Kotlin/Native 链接需要）：
   - macOS：`export OHOS_SDK_HOME="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony"`
   - Windows：环境变量 `OHOS_SDK_HOME=D:\Program Files\DevEco Studio\sdk\default\openharmony`
2. 编译 Kotlin 产物并拷到 ohosApp：`./ohosApp/build_shared.sh`
   （Windows 无 bash 时：`gradlew.bat -c settings.ohos.gradle.kts :shared-umbrella:linkDebugSharedOhosArm64`，
   再把 `shared-umbrella/build/bin/ohosArm64/debugShared/libshared.so` 拷到 `ohosApp/entry/libs/arm64-v8a/`，`libshared_api.h` 拷到 `ohosApp/entry/src/main/cpp/`）
3. DevEco Studio 打开 `ohosApp/` 目录 → ohpm 同步（`@kuikly-open/render`、`@tencent/mmkv`）→ 自动签名 → Run。

- 首次编译会下载约 500MB+ 的 Kotlin/Native 依赖（LLVM），之后缓存在 `~/.konan`。
- 改了 Kotlin 代码后要重新执行 `build_shared.sh`。
- 配置：`rawfile/app_config.example.json` 复制为 `app_config.json`（已 gitignore，可选）。日志：DevEco Log 过滤 `CarAI`。

## AI 助手（GenUI 示例）

用户用自然语言提问，模型调用工具拿到车况、充电站等数据，返回一段 UI 描述（JSON DSL），客户端解析后用 Kuikly Compose 组件渲染成卡片。
模型只能组合已注册的组件，不能自由写 UI。代码：`shared-domain/.../genui/`（引擎）+ `shared-ui-kuikly/.../genui/`（渲染与页面）。
默认离线模式（内置 DSL 样例）；配置 `llm.*` 后可切换在线模式。

## 关键设计

- **组件只有一份定义**：`ComponentRegistry.default()` 同时用于解析校验和生成 system prompt；`ToolRegistry` 同时生成 OpenAI tools schema、DSL 动作校验、风险等级。
- **数字不能由模型写出**：数值属性（如 `Gauge.value`）只接受 `"$ref:vehicle.battery_pct"`；文本里需要数字用 `{{vehicle.range_km}}`。模型在文本里直接写数字会被遮蔽为 `*` 并记日志（`ParserConfig.literalDigits` 可改为只告警）。
- **列表绑定**：`List` 可用 `source: "$ref:charging.stations"` 绑定数组，唯一的 `ListItem` 作为模板，用 `item.xxx` 引用当前元素。
- **车控分级**：查询类和低风险（开空调、闪灯鸣笛、锁车）直接执行；高风险（解锁、开后备箱、远程启动）在 `VehicleControlPanel` 里先出确认卡片。
  模型的 `vehicle_control` 调用**不会真正执行**，只会让客户端放置车控面板；如果模型漏放面板，`ControlPanelGuard` 会自动补上，所以确认流程不依赖模型是否听话。
- **样式固定**：渲染器的所有颜色、字号、圆角来自 `shared-ui-kuikly/.../genui/render/Tokens.kt`，模型只决定放什么、怎么排。

## DSL 示例

```json
{
  "type": "Column",
  "children": [
    { "type": "StatusBadge", "props": { "level": "warning", "text": "$ref:vehicle.alerts[0].text" } },
    { "type": "Gauge", "props": { "label": "电量", "value": "$ref:vehicle.battery_pct", "unit": "%" } },
    { "type": "Button", "props": { "label": "查附近充电站" }, "action": { "tool": "search_charging_stations" } }
  ]
}
```

完整的组件和属性说明见 `ComponentRegistry.promptSpec()` 生成的文本（也就是发给模型的 system prompt）。
