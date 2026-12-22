# 路由 `core.router` + `uikit.router`

## 职责
页面跳转的唯一入口：路由表（页面元信息）、前置条件（登录、协议、绑车……）、拦截器（灰度、降级、下线）、URL 跳转（deeplink / push / H5）、原生页面分流。

## 入口
页面里用门面 `Router`（`com.carai.app.uikit.router.Router`）；路由表在 `ui/router/Pages.kt`。

## 对外接口

### Router（门面）
| 方法 | 说明 |
|---|---|
| `open(page, params = {}): Boolean` | 打开页面；被拦截器拒绝返回 false |
| `openUrl("carai://page?k=v"): Boolean` | URL 跳转，scheme 不匹配返回 false |
| `openNative(name, params)` | 打开原生页面（等价 `open("native/$name")`） |
| `ensure(vararg RouteRequirement): Boolean` | 按钮级前置条件：满足返回 true，否则跳引导页并返回 false |
| `back()` | 关闭当前页 |
| `rememberLinkOpener()` | 打开服务端下发的链接：`carai://` 走路由，http(s) 用系统浏览器，空链接提示「敬请期待」 |
| `Router.core` | 底层 `AppRouter` |

### AppRouter（core）
| 方法 | 说明 |
|---|---|
| `register(vararg RouteMeta)` / `meta(page)` / `routes` | 路由表 |
| `addInterceptor(order = 0) { request, meta -> … }` | 按 `order` 从小到大执行，相同按添加顺序 |
| `requirements.rule<R> { r -> RouteRequest? }` | 登记一种前置条件的判断：满足返回 null，否则返回引导页 |
| `requirements.requireGlobally(r)` | 对所有页面生效的前置条件 |
| `finishAndResume { key -> 参数 }` | 引导页完成后继续打开原目标页（页面里直接用 `BasePage.finishAndResume()`） |
| `rejections: SharedFlow<RouteRejection>` | 被拒绝的跳转；带 `userMessage` 时由当前可见页自动 toast |
| `parseUrl(url): RouteRequest?` | 解析 `scheme://page?query`（参数自动 URL 解码） |

| 类型 | 说明 |
|---|---|
| `RouteMeta(page, title, requires = emptySet(), skipGlobalRequirements = false, extras)` | 页面元信息；协议页本身要 `skipGlobalRequirements = true` |
| `RouteRequest(page, params)` | 一次跳转请求 |
| `RouteDecision.Proceed / Redirect(request) / Reject(reason, userMessage?)` | 拦截结果；Redirect 最多连续 5 次 |
| `fun interface RouteInterceptor { fun intercept(request, meta): RouteDecision }` | 拦截器 |
| `Navigator`（SPI） | 真正打开页面；生产为 `KuiklyNavigator`，单测为 `RecordingNavigator` |
| `NativePages.PREFIX = "native/"`、`APP_SETTINGS`、`NATIVE_DEMO` | 原生页面名 |

## 一次跳转的流程
```
open(page) → 拦截器（按 order）→ 全局前置条件（隐私协议）→ 页面 requires → Navigator 打开
                 │ 拒绝 / 改道         │ 不满足：打开引导页，带上原目标
                 ▼                    ▼
           rejections（toast）   登录 / 协议 / 绑车页 → finishAndResume() → 用原目标页替换自己，并重新走一遍全部检查
```
- 拦截器先于前置条件：已下线的页面不会先要求登录。
- 多个条件逐个引导，顺序 = 规则登记顺序（登录 → 协议 → 绑车）。
- 没有登记规则的条件一律拒绝，避免漏配时放行。
- 拦截器和规则是同步的；需要请求接口才能判断的，用一个中间页处理后 `finishAndResume()`。

### 已内置前置条件（`domain/router/RouteRules.kt`）
| 条件 | 判断 | 引导页 |
|---|---|---|
| `LoginRequired` | 已登录 | `login` |
| `AgreementRequired(Agreements.X)` | 已同意当前版本；按账号记录的协议隐含登录 | `agreement?id=X` |
| `VehicleRequired` | 已绑车，隐含登录；车库未加载完时放行，由目标页处理 | `bind_vehicle` |
| 隐私协议 | 全局生效；主页由宿主直接打开，由 `PrivacyGate` 拦 | `agreement?id=privacy` |

### 新增一种前置条件（例：实名认证）
1. `RouteRules.kt`：`data object RealNameRequired : RouteRequirement`。
2. `installAppRules` 里：`requirements.rule<RealNameRequired> { if (已实名) null else RouteRequest(pages.realName) }`（`GuardPages` 加页面名）。
3. 引导页完成后调用 `finishAndResume()`；需要的页面 `requires` 加上它。页面、按钮、deeplink、原生页面同时生效。

## 用法示例
```kotlin
// 1. 新页面：@Page + Pages 常量 + 路由表登记
@Page(Pages.ORDER) internal class OrderPage : AppPage() { ... }
RouteMeta(Pages.ORDER, "订单", requires = setOf(LoginRequired))

// 2. 跳转与取参
Router.open(Pages.ORDER, mapOf("id" to 42))
val id = params.optString("id")          // 目标页

// 3. 按钮级前置条件
AppButton("点赞") { if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) like() }

// 4. 自定义拦截器（例：功能下线降级到 H5）
graph.core.router.addInterceptor { req, _ ->
    if (req.page == "old_feature") RouteDecision.Redirect(RouteRequest("webview", mapOf("url" to "..."))) else RouteDecision.Proceed
}
```

## 原生落地
参数只支持基础类型（String / Int / Long / Double / Boolean，其他会 `toString()`）。宿主 RouterAdapter 按页面名分流：

| 端 | 文件 | `native/` 处理 |
|---|---|---|
| Android | `adapter/Adapters.kt` → `KRRouterAdapter` | `native/app_settings` 打开系统设置；其他 → `NativeDemoActivity` |
| iOS | `KRRouterHandler.m` | 同上 → `NativeDemoViewController` |
| 鸿蒙 | `kuikly/AppKRRouterAdapter.ets` | 同上 → `pages/NativeDemo` |

`_replace = 1`（`RouteParams.REPLACE`）：打开新页面并移除当前页，三端 RouterAdapter 都要处理。

新增原生页面：在对应 RouterAdapter 的 `openNative` 分支里加一个 case。

## 测试
`RouterRequirementTest`（机制）、`CapabilityTest.routerInterceptorsAndUrl`、`CarAppTest.controlPageGuidesThroughPrivacyLoginAgreementAndVehicle`（业务规则）。
