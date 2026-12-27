# 新增一项原生能力（以「扫码」为例）

> 示例为讲步骤做了简化，仓库里的扫码实现见 [scan.md](../modules/scan.md)。

按「接口 → 门面 → 协议实现 → 三端原生 → 文档」五步走，业务方最终只看到第 2 步的 API。

## 1. core：定义 SPI（纯 Kotlin）
`shared-core/.../core/scan/Scan.kt`
```kotlin
interface ScanService { suspend fun scan(): String? }          // SPI：只描述能力
class FakeScanService(var result: String? = "TEST") : ScanService { override suspend fun scan() = result }
```

## 2. core：门面 + 接入容器
```kotlin
class Scanner(private val service: ScanService, private val permissions: PermissionManager) {
    suspend fun scan(): AppResult<String> {
        permissions.require(Permission.CAMERA).errorOrNull()?.let { return AppResult.Failure(it) }
        return service.scan()?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Cancelled())
    }
}
```
- `PlatformServices` 加 `val scanService: ScanService`
- `CoreGraph` 加 `val scanner by lazy { Scanner(platform.scanService, permissions) }`，`forTest` 默认用 `FakeScanService`
- `commonTest` 写单测

## 3. core：协议实现（基于 NativeChannel）
先写协议文件 `shared-core/protocol/KRScanModule.json`（方法、参数、返回、错误码，照现有的写），在 `docs/modules/bridge.md` 里加两行标记 `<!-- 生成 KRScanModule -->` `<!-- 结束 KRScanModule -->`，再运行 `python3 tools/protocol/gen.py`，得到 `ScanProtocol`、`ScanSamples` 和文档表格。调用方式有同步 `sync`、异步单次 `once`、只发不收 `post`、异步多次 `stream`（照 `KRSocketModule.json` 写 `events`）；数组里是对象时写 `item` 和 `fields`（照 `KRMediaModule.json`）。

`shared-core/.../bridge/` 里加实现（Kuikly 页面和原生页面两条通道共用这一份；`ChannelServices.kt` 已经很长，新的单独建文件）：
```kotlin
class NativeScanService(private val channel: NativeChannel) : ScanService {
    override suspend fun scan(): String? = try {
        ScanProtocol.scan(channel).text
    } catch (e: NativeException) {
        if (e.code == ScanProtocol.ScanErrors.CANCELLED) null else throw ScanException(e.code, e.message.orEmpty())
    }
}
```
- `NativeModuleNames` 加 `const val SCAN = "KRScanModule"`，并加进 `all`（Kuikly 页面据此自动注册通用 `ChannelModule`）
- `ChannelPlatformServices` 加 `override val scanService: ScanService = NativeScanService(channel)`
- `commonTest` 用生成的 `ScanSamples.channel()` 写协议单测（参考 `ProtocolTest`）

## 4. 三端原生
| 端 | 新建 | 注册 |
|---|---|---|
| Android | `androidApp/.../module/KRScanModule.kt`（继承 `KuiklyRenderBaseModule`，`call(method, params, callback)`，回调用 `ModuleSupport.reply`；Context 用 `appContext` / `hostActivity`） | `KuiklyRenderActivity.registerExternalModule` + `host/HostRuntime.kt` 的 `AndroidNativeHost.factories` |
| iOS | `iosApp/iosApp/Modules/KRScanModule.h/.m`（继承 `KRBaseModule`，`- (id)scan:(NSDictionary *)args`，回调 `KRReply(KRCallback(args), ...)`） | 自动发现；**运行 `ruby iosApp/scripts/gen_xcodeproj.rb && (cd iosApp && pod install)`**。Swift 类要写成 `@objcMembers public final class`，给 ObjC 调用的方法也要 `public`：工程没有桥接头文件，不是 `public` 的不会导出 |
| 鸿蒙 | `ohosApp/.../modules/KRScanModule.ets`（继承 `KuiklyRenderBaseModule`，`syncMode()` 返回 false；Context 用 `AppGlobal`） | `KuiklyViewDelegate.ets`（宿主通道复用） |

Module 要能在**没有 Kuikly 页面**时工作（原生页面调共享逻辑时走宿主通道），所以不要依赖 Kuikly 页面的 context，用上面的宿主兜底。

原生 SDK 的初始化写在三端 `KRSystemModule` 的 `initSdk`，由启动任务决定什么时候做（[startup](../modules/startup.md)）；需要的权限声明放 Manifest / Info.plist / module.json5。

## 5. 文档与验证
- `python3 tools/check/rules.py` 会核对三端的方法、字段类型、错误码；`docs/modules/` 新建 `scan.md`（职责 / 入口 / 接口 / 示例 / 原生 / 测试）
- `./gradlew :shared-core:jvmTest :shared-domain:jvmTest`
- `./gradlew :androidApp:assembleDebug`
- `./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64`
- iOS 在 Mac 上编译；鸿蒙在 DevEco 里编译 ArkTS

## 只需要一端有的能力
仍然走 SPI：其他端实现返回 `AppError.Platform("unsupported", "当前平台不支持")`，业务代码不用写平台判断。
