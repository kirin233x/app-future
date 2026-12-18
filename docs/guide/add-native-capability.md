# 新增一项原生能力（以「扫码」为例）

按「接口 → 门面 → 桥接 → 三端原生 → 文档」五步走，业务方最终只看到第 2 步的 API。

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

## 3. uikit：桥接
`shared-uikit/.../bridge/ScanBridge.kt`
```kotlin
/** 协议：scan（异步单次）{} → {ok:true, text} / {ok:false, code:"cancelled"} */
class ScanModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRScanModule" }
}
class NativeScanService : ScanService {
    override suspend fun scan(): String? {
        val r = KuiklyPlatform.module<ScanModule>(ScanModule.MODULE_NAME).call("scan")
        return if (r.ok) r.data.optString("text") else null
    }
}
```
- `KuiklyPlatformServices` 加 `override val scanService: ScanService = NativeScanService()`
- `NativeModules.create()` 加 `ScanModule.MODULE_NAME to ScanModule()`

## 4. 三端原生
| 端 | 新建 | 注册 |
|---|---|---|
| Android | `androidApp/.../module/KRScanModule.kt`（继承 `KuiklyRenderBaseModule`，`call(method, params, callback)`，回调用 `ModuleSupport.reply`） | `KuiklyRenderActivity.registerExternalModule` |
| iOS | `iosApp/iosApp/Modules/KRScanModule.h/.m`（继承 `KRBaseModule`，`- (id)scan:(NSDictionary *)args`，回调 `KRReply(KRCallback(args), ...)`） | 自动发现；**运行 `ruby iosApp/scripts/gen_xcodeproj.rb && (cd iosApp && pod install)`** |
| 鸿蒙 | `ohosApp/.../modules/KRScanModule.ets`（继承 `KuiklyRenderBaseModule`，`syncMode()` 返回 false） | `KuiklyViewDelegate.ets` |

原生 SDK 初始化放宿主：`MainApplication` / `AppDelegate` / `EntryAbility`；需要的权限声明放 Manifest / Info.plist / module.json5。

## 5. 文档与验证
- `docs/modules/bridge.md` 补协议表，`docs/modules/` 新建 `scan.md`（职责 / 入口 / 接口 / 示例 / 原生 / 测试）
- `./gradlew :shared-core:jvmTest :shared-domain:jvmTest`
- `./gradlew :androidApp:assembleDebug`
- `./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64`
- iOS 在 Mac 上编译；鸿蒙在 DevEco 里编译 ArkTS

## 只需要一端有的能力
仍然走 SPI：其他端实现返回 `AppError.Platform("unsupported", "当前平台不支持")`，业务代码不用写平台判断。
