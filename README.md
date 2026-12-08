# AI 入口 + 生成式 UI Demo（Kuikly）

用户用自然语言提问，模型调用工具拿到车况、充电站等数据，返回一段 UI 描述（JSON DSL）。
客户端把 DSL 解析成节点树，用 Kuikly Compose 组件渲染成卡片。模型只能组合已注册的组件，不能自由写 UI。

## 快速开始（Android）

环境：Android Studio（Ladybug 或更新）、JDK 17+、Android SDK 34。

1. 复制配置文件：`cp local.properties.example local.properties`，填写 `sdk.dir`。
   Android Studio 打开工程时也会自动生成 `sdk.dir`。
2. （可选）在线模式需要再填写大模型配置：
   ```properties
   llm.baseUrl=https://api.openai.com/v1   # 任意 OpenAI 兼容接口，需支持 tools / function calling
   llm.apiKey=sk-xxxx
   llm.model=gpt-4o-mini
   ```
   `local.properties` 已在 `.gitignore` 中，不会提交。
3. 用 Android Studio 打开仓库根目录，运行 `androidApp`。也可以用命令行：
   ```bash
   ./gradlew :androidApp:installDebug
   ```
4. App 启动后直接进入 AI 入口页，默认是**离线模式**：点底部快捷问题即可看到内置 DSL 样例渲染出的卡片。
   右上角「设置」里可以切换在线/离线、切换车况 mock 数据（正常 / 电量低 / 胎压低）、模拟车控失败、显示解析日志。

单元测试（不需要 Android 环境）：

```bash
./gradlew :genui-core:jvmTest
```

## iOS（需要 macOS + Xcode）

前置：Xcode 15+、CocoaPods（`sudo gem install cocoapods` 或 `brew install cocoapods`）、JDK 17，以及能用于 Android 构建的 `local.properties`（Gradle 配置阶段需要 `sdk.dir`）。

```bash
./gradlew :shared:generateDummyFramework   # 生成占位 framework，pod install 需要
cd iosApp && pod install                    # 生成 iosApp.xcworkspace
open iosApp.xcworkspace                     # 注意打开 workspace，不是 xcodeproj
```

在 Xcode 里选 `iosApp` scheme + 模拟器，Run。编译时 `shared` pod 的脚本会自动调用 `./gradlew :shared:syncFramework` 编出 Kotlin framework（首次较慢）。

- 真机运行需在 Signing & Capabilities 里选你的 Team，必要时改 Bundle Identifier。
- 在线模式：把 `iosApp/iosApp/LLMConfig.example.plist` 复制为同目录的 `LLMConfig.plist` 并填写（已 gitignore）；不提供则只能离线模式。
- Kotlin 异常日志：Xcode 控制台搜 `[KuiklyDemo]`。

## 鸿蒙 HarmonyOS（需要 DevEco Studio）

鸿蒙要用腾讯定制的 Kotlin 工具链 `2.0.21-KBA-010`（官方 Kotlin 不支持 ohos），和 Android/iOS 的 Kotlin 2.1.21 不能混在一次构建里，所以单独一套 Gradle 文件：`settings.ohos.gradle.kts` + 各模块的 `build.ohos.gradle.kts`（源码仍是同一份 commonMain）。依赖来自腾讯镜像 `mirrors.tencent.com`。

前置：DevEco Studio 5.0+（含 HarmonyOS SDK API 12+）、JDK 17。Kotlin/Native 链接需要鸿蒙 SDK 的 LLVM：
- macOS / Linux：必须设置 `OHOS_SDK_HOME`（否则链接时报 `OHOS SDK is not found`），如 `export OHOS_SDK_HOME="/Applications/DevEco-Studio.app/Contents/sdk/default/openharmony"`
- Windows：环境变量 `OHOS_SDK_HOME=D:\Program Files\DevEco Studio\sdk\default\openharmony`

步骤：

```bash
./ohosApp/build_shared.sh          # = ./gradlew -c settings.ohos.gradle.kts :shared:linkDebugSharedOhosArm64 + 拷贝产物
```

Windows 没有 bash 时手动两步：`gradlew.bat -c settings.ohos.gradle.kts :shared:linkDebugSharedOhosArm64`，再把 `shared/build/bin/ohosArm64/debugShared/libshared.so` 拷到 `ohosApp/entry/libs/arm64-v8a/`，`libshared_api.h` 拷到 `ohosApp/entry/src/main/cpp/`。

然后用 DevEco Studio 打开 `ohosApp/` 目录 → 等 ohpm 同步（拉 `@kuikly-open/render`）→ File > Project Structure > Signing Configs 勾选自动签名 → 选真机或模拟器（模拟器需 Apple Silicon Mac / x86 Windows 对应镜像）→ Run。

- 改了 Kotlin 代码后要重新执行 `build_shared.sh`，再在 DevEco 里 Run。
- 在线模式：把 `ohosApp/entry/src/main/resources/rawfile/llm_config.example.json` 复制为同目录 `llm_config.json` 并填写（已 gitignore）。
- 日志：DevEco Log 窗口过滤 `KuiklyDemo`；Kotlin 未捕获异常会弹窗显示堆栈。

## 模块结构

```
genui-core/   纯 Kotlin 跨端逻辑（commonMain，目标 jvm / android / iOS）
  registry/   ComponentRegistry：组件定义（属性、类型、子节点、动作）→ 自动生成给模型的组件说明
  dsl/        DslParser：JSON → UiNode，非法内容丢弃或降级并记录日志，永不抛异常
  binding/    DataContext + Binder：$ref:path / {{path}} 从工具真实数据取值
  action/     ActionDispatcher（风险分级）、ControlStateMachine（车控异步状态机）
  tools/      ToolRegistry（function calling schema）+ MockVehicleBackend（三组车况、充电站、车控）
  agent/      SystemPrompt、OnlineAgent（function calling 循环）、OfflineAgent + 内置 DSL 样例
shared/       Kuikly 共享模块（commonMain）：渲染器、VehicleControlPanel、Demo 页面
androidApp/   Android 宿主壳：Kuikly 容器 Activity + 适配器，local.properties → BuildConfig → pageData
```

## 关键设计

- **组件只有一份定义**：`ComponentRegistry.default()` 同时用于解析校验和生成 system prompt；`ToolRegistry` 同时生成 OpenAI tools schema、DSL 动作校验、风险等级。
- **数字不能由模型写出**：数值属性（如 `Gauge.value`）只接受 `"$ref:vehicle.battery_pct"`；文本里需要数字用 `{{vehicle.range_km}}`。模型在文本里直接写数字会被遮蔽为 `*` 并记日志（`ParserConfig.literalDigits` 可改为只告警）。
- **列表绑定**：`List` 可用 `source: "$ref:charging.stations"` 绑定数组，唯一的 `ListItem` 作为模板，用 `item.xxx` 引用当前元素。
- **车控分级**：查询类和低风险（开空调、闪灯鸣笛、锁车）直接执行；高风险（解锁、开后备箱、远程启动）在 `VehicleControlPanel` 里先出确认卡片。
  模型的 `vehicle_control` 调用**不会真正执行**，只会让客户端放置车控面板；如果模型漏放面板，`ControlPanelGuard` 会自动补上，所以确认流程不依赖模型是否听话。
- **样式固定**：渲染器的所有颜色、字号、圆角来自 `shared/.../render/Tokens.kt`，模型只决定放什么、怎么排。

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
