# 路由 `core.router` + `uikit.router`

## 职责
页面跳转的唯一入口：路由表（页面元信息）、拦截器（登录校验、灰度、降级）、URL 跳转（deeplink / push / H5）、原生页面分流。

## 入口
页面里用门面 `Router`（`com.carai.app.uikit.router.Router`）；路由表在 `ui/router/Pages.kt`。

## 对外接口

### Router（门面）
| 方法 | 说明 |
|---|---|
| `open(page, params = {}): Boolean` | 打开页面；被拦截器拒绝返回 false |
| `openUrl("carai://page?k=v"): Boolean` | URL 跳转，scheme 不匹配返回 false |
| `openNative(name, params)` | 打开原生页面（等价 `open("native/$name")`） |
| `back()` | 关闭当前页 |
| `Router.core` | 底层 `AppRouter` |

### AppRouter（core）
| 方法 | 说明 |
|---|---|
| `register(vararg RouteMeta)` / `meta(page)` / `routes` | 路由表 |
| `addInterceptor(RouteInterceptor)` | 按添加顺序执行 |
| `parseUrl(url): RouteRequest?` | 解析 `scheme://page?query`（参数自动 URL 解码） |

| 类型 | 说明 |
|---|---|
| `RouteMeta(page, title, requireLogin = false, extras)` | 页面元信息 |
| `RouteRequest(page, params)` | 一次跳转请求 |
| `RouteDecision.Proceed / Redirect(request) / Reject(reason)` | 拦截结果；Redirect 最多连续 5 次 |
| `fun interface RouteInterceptor { fun intercept(request, meta): RouteDecision }` | 拦截器 |
| `Navigator`（SPI） | 真正打开页面；生产为 `KuiklyNavigator`，单测为 `RecordingNavigator` |
| `NativePages.PREFIX = "native/"`、`APP_SETTINGS`、`NATIVE_DEMO` | 原生页面名 |

### 已内置拦截器
`LoginRequiredInterceptor`（domain）：`requireLogin = true` 且未登录 → 跳 `login`，带 `redirect` / `redirectParams`；`LoginPage` 登录成功后自动跳回原页面。

## 用法示例
```kotlin
// 1. 新页面：@Page + Pages 常量 + 路由表登记
@Page(Pages.ORDER) internal class OrderPage : AppPage() { ... }
RouteMeta(Pages.ORDER, "订单", requireLogin = true)

// 2. 跳转与取参
Router.open(Pages.ORDER, mapOf("id" to 42))
val id = params.optString("id")          // 目标页

// 3. 自定义拦截器（例：功能下线降级到 H5）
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

新增原生页面：在对应 RouterAdapter 的 `openNative` 分支里加一个 case。

## 测试
`CapabilityTest.routerInterceptorsAndUrl`。
