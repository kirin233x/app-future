# 逻辑跨端、页面原生

有些页面不适合用 Kuikly 写，例如地图、相机、播放器、已有的原生页面、强依赖系统控件的页面。这时页面用原生写（Android View / Compose，iOS UIKit / SwiftUI，鸿蒙 ArkUI），**业务逻辑仍然只写一份**（`shared-domain`），三端原生页面调用同一套共享逻辑。

共享逻辑包括登录态、环境、主题、埋点、路由拦截、接口请求、KV 等。原生页面和 Kuikly 页面用的是**同一个 `AppGraph`**：在 Kuikly 页面登录，原生页面立即变成已登录；反过来也一样。

## 1. 整体结构

```
                ┌─────────────── 共享层（一份 Kotlin） ───────────────┐
 Kuikly 页面 ──►│ AppPage.graph ─┐                                    │
                │                ├─► AppGraph（登录态/环境/主题/埋点…） │
 原生页面 ─────►│ AppHost.call ──┘   CoreGraph（平台能力）             │
 (JSON 接口)    │   └ NativeApi + NativeEndpoints                      │
                └──────────────────────────┬──────────────────────────┘
                                           │ 平台能力（KV/网络/定位…）
                          RoutingChannel ──┤
         Kuikly 线程 + 有页面：KuiklyChannel（Kuikly Module 通道）
         其余（原生页面、没有 Kuikly 页面）：宿主通道 HostChannel
                                           ▼
                三端 KR*Module（同一批类，两条通道共用）
```

- **AppRuntime**（`shared-ui-kuikly/.../runtime/AppRuntime.kt`）是共享层运行时：App 启动时由宿主调用 `AppHost.start(host, config)` 初始化；Kuikly 页面先于宿主启动时由 `AppPage` 兜底初始化。全进程只有一份 `CoreGraph` + `AppGraph`。
- **AppHost**（`shared-umbrella/.../host/AppHost.kt`）是给宿主的入口：`start / call / subscribe / cancel`，参数和返回都是 JSON 字符串，所以 ObjC、ArkTS 都能直接用。
- **宿主通道**：没有 Kuikly 页面时，共享层调原生能力走宿主实现的 `NativeHost.call(module, method, params, callback)`，宿主直接实例化 `KR*Module` 去调。所以**不需要为原生页面再写一套原生能力**。
- **NativeApi**（`shared-core/.../bridge/NativeApi.kt`）是 JSON 接口表；**NativeEndpoints**（`shared-domain/.../host/NativeEndpoints.kt`）登记业务接口。接口清单见 [native-api.md](../modules/native-api.md)。

## 2. 线程

| | 说明 |
|---|---|
| 调用方 | 原生页面**在主线程**调 `AppHost.call / subscribe / cancel` |
| 回调 | 回复和订阅推送都在主线程（共享层的协程跑在 `HostDispatcher`，即宿主 `runOnMain`） |
| `NativeHost.runOnMain` | 必须**异步 post** 到主线程，不能就地执行（它是协程调度器） |
| Kuikly 页面 | 仍在 Kuikly 线程；共享状态是 `StateFlow`，Kuikly 收集方会自动切回 Kuikly 线程，两边同时读写是安全的 |
| 平台能力 | `RoutingChannel` 按调用线程选通道：Kuikly 线程（且有 Kuikly 页面）走 Kuikly Module，其余走宿主通道 |

## 3. 三端用法

### Android（Kotlin，可直接用类型化 API）

宿主本身是 Kotlin，可以直接用 `AppRuntime.graph`，不必走 JSON。参考 `androidApp/.../NativeDemoActivity.kt`。

```kotlin
// MainApplication.onCreate：适配器设置之后
HostRuntime.start(this)        // → AppHost.start(AndroidNativeHost, globalConfig)

class OrderActivity : AppCompatActivity() {
    private val scope = AppRuntime.newScope()          // 主线程协程，onDestroy 里 cancel
    private val graph get() = AppRuntime.graph

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        scope.launch { graph.sessionManager.state.collect { render(it) } }   // 订阅登录态
        button.setOnClickListener {
            scope.launch { graph.mall.orderRepository.list().onSuccess { ... }.onFailure { toast(it.userMessage) } }
        }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
```

也可以用 JSON 接口：`AppHost.call("app.info", "{}") { json -> ... }`。

### iOS（ObjC / Swift，用 KRAppApi）

参考 `iosApp/iosApp/NativeDemoViewController.m`。

```objc
// AppDelegate：MMKV 初始化之后
[SharedAppHost.shared startHost:[KRNativeHost shared] config:[AppPageData runtimeConfigJSON]];

// 页面
[KRAppApi call:@"auth.login" params:@{@"phone": phone, @"code": code} completion:^(NSDictionary *r) {
    if ([r[@"ok"] boolValue]) { ... } else { [self toast:r[@"message"]]; }
}];
int32_t sid = [KRAppApi subscribe:@"session" handler:^(NSDictionary *r) { [self render:r[@"data"]]; }];
// dealloc
[KRAppApi cancel:sid];
```

`KRNativeHost`（`iosApp/iosApp/Host/`）按类名反射 `KR*Module`，新增 Module 不用改它。

### 鸿蒙（ArkTS，用 AppHost.ets）

参考 `ohosApp/entry/src/main/ets/pages/NativeDemo.ets`。

```ts
// EntryAbility.onCreate：MMKV、AppGlobal、适配器之后
AppHost.start(this.context);
AppHost.launch('normal');   // 要显示界面；三端都要调，见 startup.md

// 页面
const r = await AppHost.call('auth.login', { phone, code });
if (!r.ok) { promptAction.showToast({ message: r.message }); }
aboutToAppear() { this.sid = AppHost.subscribe('session', (r) => this.session = r.data as SessionView); }
aboutToDisappear() { AppHost.cancel(this.sid); }
```

通道：Kotlin（`shared-umbrella/src/ohosArm64Main/.../OhosHostGlue.kt` 的 `@CName` 导出）↔ C++（`entry/src/main/cpp/host_bridge.cpp`，N-API + threadsafe function）↔ ArkTS（`kuikly/host/AppHost.ets`）。Module 实例来自 `KuiklyViewDelegate.getCustomRenderModuleCreatorRegisterMap()`，新增 Module 只登记那一处。

## 4. 新增一个接口

在 `NativeEndpoints.register` 里加一行，三端原生页面立即可用：

```kotlin
api.register("order.address.list") { graph.mall.addressRepository.list() } // AppResult 自动转成 ok / 错误码
api.register("order.detail") { p -> graph.mall.orderRepository.order(p.str("id")) }
api.topic("messages.unread") { graph.messageApi.unread }                  // Flow：订阅时推当前值和之后每次变化
```

- 返回值：`AppResult` 成功取 `data`、失败转错误码；其它值（`Map`、`List`、`@Serializable` 对象、基础类型、`null`）原样作为 `data`；抛 `NativeApiException(code, msg)` 返回指定错误。
- 参数：`p.str`（必填，缺了返回 `invalid_params`）、`strOrNull / int / long / bool / obj / map`。
- **不要把 token、密钥返回给原生页面**；手机号等敏感字段用 `Masker` 脱敏后返回（参考 `session`）。
- 在 `shared-domain/src/commonTest/.../NativeApiTest.kt` 补单测（`NativeApi` 可以直接在 JVM 上调）。

## 5. 路由

原生页面也登记在路由表里（`ui/router/Pages.kt`），页面名以 `native/` 开头：

```kotlin
const val NATIVE_PROFILE = "native/profile"
RouteMeta(Pages.NATIVE_PROFILE, "原生页面（共享逻辑）", extras = mapOf("native" to "1"))
```

- Kuikly 页面打开原生页：`Router.push(Pages.NATIVE_PROFILE, params)`，经过同一套拦截器与前置条件（`RouteMeta.requires`，不满足时先去登录 / 协议 / 绑车页）。
- 原生页面跳转：`AppHost.call("router.push", {page, params})`，返回 `router.back {result}`，还有 `router.replace / backTo / toMain / pushForResult`（[native-api](../modules/native-api.md)），规则与 Kuikly 页面完全相同。
- 新增原生页面要在宿主页面栈里加分支：Android `host/PageStack.kt` 的 `intentFor`（Activity 继承 `RouteActivity`、`exported=false`）、iOS `Host/KRPageStack.m` 的 `controllerForPage:params:`、鸿蒙 `kuikly/PageStack.ets` 的 `urlOf`（并在 `main_pages.json` 登记，复制 `NativeDemo.ets` 的 `pageTransition`）。

## 6. 埋点

Kuikly 页面的 PV 由 `BasePage` 自动上报；原生页面要自己报（三端示例都已写好）：

| 时机 | 调用 |
|---|---|
| 页面可见（Android `onResume`、iOS `viewDidAppear`、鸿蒙 `onPageShow`） | `tracker.pageView {page}` |
| 页面不可见（`onPause` / `viewWillDisappear` / `onPageHide`） | `tracker.pageLeave {page, durationMs}` |
| 点击 | `tracker.click {id, params}` |

页面名用路由名（如 `native/profile`），与 Kuikly 页面的 PV 在同一个埋点通道里。

## 7. 注意

- `AppHost.start` 要在 MMKV 初始化、日志适配器设置之后、第一个页面创建之前调用；只需一次（重复调用忽略）。
- 原生页面拿到的是共享层的数据，不要在原生侧再缓存一份登录态；需要实时性就订阅 topic。
- iOS 的 ObjC 方法名由 Kotlin/Native 生成（`SharedAppHost`、`SharedNativeHost`），升级 Kotlin 后如果编译报找不到选择器，打开 `shared.framework/Headers/shared.h` 对照修改 `KRNativeHost.m`。
