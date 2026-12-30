# 模块依赖与版本

## 1. 模块依赖
```mermaid
graph TD
  A[androidApp] --> U[shared-umbrella]
  I[iosApp] -- shared.framework --> U
  O[ohosApp] -- libshared.so --> U
  U --> K[shared-ui-kuikly]
  K --> D[shared-domain]
  K --> T[shared-uikit]
  D --> C[shared-core]
  T --> C
```
| 模块 | 直接依赖 | 不允许 |
|---|---|---|
| `shared-core` | kotlinx serialization / coroutines / datetime | Kuikly、其他模块 |
| `shared-domain` | core | Kuikly、uikit |
| `shared-uikit` | core、Kuikly core / compose | domain |
| `shared-ui-kuikly` | domain、uikit、Kuikly | — |
| `shared-umbrella` | 以上全部；只放宿主入口 | 业务代码 |
| 三端宿主 | 只引 umbrella + 各自的原生库 | 直接引其他共享模块 |

前四行由 Gradle 依赖保证，越界引用编译不过。共享层内部的运行时容器是 `CoreGraph`（平台能力）和 `AppGraph`（业务），见 [ARCHITECTURE](ARCHITECTURE.md) 第 4 节。

## 2. 工具链
Android / iOS 与鸿蒙是**两次独立的构建**，源码相同、Kotlin 编译器不同，不能合并。

| | Android / iOS | 鸿蒙 |
|---|---|---|
| 入口 | `settings.gradle.kts`、`build.gradle.kts` | `settings.ohos.gradle.kts`、`build.ohos.gradle.kts` |
| 版本目录 | `gradle/libs.versions.toml` | `gradle/libs.ohos.versions.toml` |
| Kotlin / KSP | 2.1.21 / 2.1.21-2.0.1 | 2.0.21-KBA-010 / 2.0.21-1.0.27 |
| Kuikly | 2.32.0-2.1.21 | 2.32.0-2.0.21-ohos |
| Gradle / AGP | 8.11.1 / 8.7.3 | 8.11.1 / — |
| 系统版本 | Android 8.0（minSdk 26）、compileSdk 34；iOS 16.0 | HarmonyOS 6.0.2（API 22） |

## 3. 三方库
**共享层**（必须有鸿蒙版本）

| 库 | Android / iOS | 鸿蒙 | 用途 |
|---|---|---|---|
| kotlinx-serialization-json | 1.7.3 | 1.7.1-KBA-003 | JSON |
| kotlinx-coroutines-core | 1.8.1 | 1.8.0-KBA-002 | 协程 |
| kotlinx-datetime | 0.6.2 | 0.6.0-RC.2-KBA-003 | 时间；鸿蒙更高版本依赖公网拿不到的包，不要升 |

**宿主**（版本写在各端自己的清单里）

| 端 | 库 |
|---|---|
| Android（`libs.versions.toml`） | OkHttp 4.12（HTTP、长连接）、MMKV 2.4.3、Glide 4.16（图片）、zxing-android-embedded 4.3（扫码）、Filament 1.72.0（3D 车模）、Lottie 6.7.1、androidx biometric / window / exifinterface / core / appcompat；recyclerview 与 dynamicanimation 是 Kuikly 渲染器运行时需要但没有声明的，不能删 |
| iOS（`Podfile`） | OpenKuiklyIOSRender 2.32.0、MMKV 2.4.3、Alamofire ~> 5.9、SDWebImage ~> 5.19、Filament 1.72.0（3D 车模）、lottie-ios 4.6.1 |
| 鸿蒙（`entry/oh-package.json5`） | @kuikly-open/render 2.32.0、@tencent/mmkv 2.4.3、@ohos/lottie 2.0.38，其余用系统 Kit（3D 车模用 ArkGraphics 3D） |
| 测试 | kotlin-test、coroutines-test、JUnit 4.13、Robolectric 4.14 |

下载源：Maven Central、Google、`mirrors.tencent.com`（Kuikly 和鸿蒙 Kotlin 只在这里）、CocoaPods CDN、ohpm。

`iosApp/Podfile.lock` 和 `oh-package-lock.json5` 目前没有入库，`~>` 的库会随时间取到更新的小版本；多人开发或发布前建议把两个锁文件加进来。

## 4. 新增依赖
1. 先看 `core` 和系统 API 能不能做到。
2. **commonMain 要用**：确认腾讯镜像有鸿蒙版本（通常带 `-KBA-`），两个 toml 用同一个 alias 各加一条，两份构建文件都加。
3. **只有某一端用**：放宿主，经 Module 暴露给共享层（[add-native-capability](guide/add-native-capability.md)）。Android 的只加到 `libs.versions.toml`。
4. 涉及设备信息或联网的 SDK，初始化放在隐私协议同意之后（启动任务加 `needsPrivacy = true`；统计类 SDK 放 `Telemetry.enable`）。

## 5. 升级
| 升级 | 要一起改 | 注意 |
|---|---|---|
| Kuikly | 两个 toml、`Podfile`、`oh-package.json5`、本地的 Kuikly 参考源码 | 三端必须同一版本；先确认 CocoaPods 和 ohpm 都已发布该版本 |
| Kotlin（Android / iOS） | `kotlin`、`ksp`、`kuikly` 后缀 | Kuikly 要有对应 Kotlin 后缀的版本 |
| Kotlin（鸿蒙） | 以上三项 + 三个 kotlinx 库 | 只能用腾讯发布的 KBA 版本 |
| Filament（3D 车模） | toml、`Podfile`，再用新版本的 `cmgen` 重新生成场景（`tools/car-model/environments.mjs`） | Android、iOS 必须同一版本；先确认 CocoaPods 已发布，它常比 Maven 晚很多。升级后用 `render.mjs` 出图对比 |
| Lottie | toml、`Podfile`、`oh-package.json5` | 三端是三个不同的库，版本号各走各的；升级后把 `assets/lottie/` 的动画都看一遍 |
| MMKV | toml、`Podfile`、`oh-package.json5` | 三端可分别升，建议一致 |

升级后跑 [TESTING](TESTING.md) 的全部自动化测试，再按真机清单过一遍。
