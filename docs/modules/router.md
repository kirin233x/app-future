# 路由 `core.router` + `uikit.router`

## 职责
页面跳转的唯一入口：打开 / 替换 / 返回 / 回主页、带结果返回、转场、路由表、前置条件（登录、协议、绑车……）、拦截器（灰度、降级、下线）、Deep Link、原生页面。

页面里用门面 `Router`（`com.carai.app.uikit.router.Router`），原生页面用 `AppHost.call("router.push", …)`（见 [native-api](native-api.md)），路由表在 `ui/router/Pages.kt`。可交互演示：页面 `demo_router`。

## 跳转
```kotlin
Router.push(Pages.ORDER, mapOf("id" to 1))            // 打开；目标页 params.optString("id")
Router.push(Pages.NATIVE_PROFILE)                      // 原生页面同样用 push（页面名 native/xxx）
Router.push(Pages.X, transition = RouteTransition.BOTTOM)
Router.replace(Pages.PAY_RESULT)                       // 替换当前页

Router.back()                                          // 关闭当前页
Router.backTo(2)                                       // 退两级，中间页不会闪过
Router.backTo(Pages.ORDER)                             // 退到最近的该页，不在栈里返回 false
Router.toMain("service")                               // 清掉主页上面的所有页面，并切到「服务」

val city = Router.pushForResult<String>(Pages.CITY) ?: return   // 挂起等结果
Router.back("beijing")                                          // 目标页交回结果
```

| 方法 | 边界行为 |
|---|---|
| `push(page, params, transition?)` | 被拦截器拒绝返回 false。400ms 内重复打开同一页面（页面名和参数都相同）只开一次 |
| `replace(...)` | 当前是主页时等于 `push`，栈底始终是主页 |
| `back(result?)` | 400ms 内连点只退一页；主页上调用没有效果，不会退出 App |
| `backTo(delta)` | `<= 0` 无操作；超过栈深时退到主页 |
| `backTo(page)` | 不在栈里返回 false，不跳转 |
| `toMain(tab?)` | 主页不在栈里时新建主页并清掉其余页面。`push(Pages.HOME)`、`carai://home?tab=service` 等价于它。旧链接 `tab=me` 会在主页上打开 `Pages.ME` |
| `pushForResult<T>(...)` | 返回键、手势返回、被清栈、被拒绝、类型不符都返回 `null`，不会一直挂起。中途经过登录 / 被 `replace` 时，由最后替换上来的页面给结果。发起方页面销毁后不再交付 |
| `openUrl(url, source)` | 不是本 App 的链接返回 false |
| `ensure(vararg RouteRequirement)` | 按钮级前置条件：满足返回 true，否则跳引导页并返回 false |
| `meets(requires): Boolean` | 只检查是否满足，不跳转（助手据此决定能不能让大模型查询数据） |
| `stack` / `canGoBack`、`Router.core.stackFlow` | 当前页面栈（栈底在前） |
| `rememberLinkOpener()` | 打开服务端下发的链接：本 App 的走路由，其余 http(s) 用浏览器，空链接提示「敬请期待」 |

参数只支持基础类型（String / Int / Long / Double / Boolean，其他会 `toString()`）。`_` 开头和 `redirect` 等保留名（`RouteParams`）不要用作业务参数。结果是进程内的对象，跨原生页面时只用基础类型 / Map / List。

## 路由表
```kotlin
RouteMeta(Pages.POST_DETAIL, "帖子详情", exported = true, links = listOf("/post/:id"))
```
| 字段 | 说明 |
|---|---|
| `requires` / `skipGlobalRequirements` | 前置条件，见下 |
| `exported` | 允许浏览器 / 推送 / 扫码直接打开，默认 false |
| `links` | https 链接的 path 规则，`:id` 成为页面参数 |
| `transition` | 默认转场：`SLIDE` 右滑、`BOTTOM` 底部弹出、`FADE` 淡入、`NONE`。返回播放反向动画 |
| `launchMode` | `STANDARD` / `SINGLE_TOP`（栈顶已是同页同参数时不重复打开） |

新页面三步：`@Page(Pages.ORDER)`、`Pages` 加常量、`AppRoutes` 加 `RouteMeta`。没登记或 `@Page` 名字写错时打开降级页 `not_found`：调试包显示原因和页面名，正式包显示友好文案；两种包都写错误日志。

## 一次跳转的流程
```
push / replace / toMain → 拦截器（按 order）→ 全局前置条件（隐私协议）→ 页面 requires → Navigator → 宿主
                             │ 拒绝 / 改道         │ 不满足：打开引导页，带上原目标
                             ▼                    ▼
                       rejections（toast）   登录 / 协议 / 绑车页 → finishAndResume() → 用原目标页替换自己，并重新走一遍全部检查
```
- 拦截器先于前置条件：已下线的页面不会先要求登录。
- 多个条件逐个引导，顺序 = 规则登记顺序（登录 → 协议 → 绑车）。没有登记规则的条件一律拒绝。
- 拦截器和规则是同步的；需要请求接口才能判断的，用一个中间页处理后 `finishAndResume()`。

```kotlin
graph.core.router.addInterceptor { req, _ ->   // 例：功能下线
    if (req.page == "old_feature") RouteDecision.Reject("offline", "该功能已下线") else RouteDecision.Proceed
}
```
页面删掉、但外面还有旧链接时，用 `Redirect` 改到新的地方，例子见 `AppRoutes` 里的 `vehicle_control`（已并入爱车页）。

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

## Deep Link

| 链接 | 结果 |
|---|---|
| `carai://post_detail?id=1` | 页面名直达（不区分大小写） |
| `carai://post/1`、`https://app.example.com/post/1?from=x` | 按 `links` 规则匹配；固定段多的优先；query 也是页面参数 |
| `carai://car_model?id=X7`、`carai://car_order?id=…`、`carai://car?vin=…` | 某款车、某张整车订单、某辆自己的车，全部见 [car-sale](car-sale.md#从外部打开) |
| `carai://` | 只唤起 App，保持当前页面 |
| `carai://home?tab=service` | 回主页并切 Tab |
| 没有对应页面、或页面没有 `exported` | 降级页 `not_found` |
| 其他域名 / 其他 scheme / 非 https | `openUrl` 返回 false，由调用方交给浏览器 |

安全规则（`core/router/DeepLinks.kt`，单测 `DeepLinksTest`）：外部来源只能打开 `exported` 页面；链接里的保留参数丢弃；带用户信息、控制字符、`..`、超过 2048 字符的链接不解析。目标页仍要把参数当作不可信输入。

启动时机（三端一致）：
- **热启动**：在当前页面之上打开。
- **冷启动**：先记下链接，等主页入栈后再打开（无转场），返回能回到主页。
- **隐私协议未同意 / 未登录**：先走引导页，完成后继续打开原目标。

### 来源标记
| `LinkSource` | 场景 | 谁传 |
|---|---|---|
| `APP`（默认） | 自己的代码、业务接口下发 | 不受 `exported` 限制 |
| `SYSTEM` `"link"` | scheme、https 链接 | 三端系统入口已接好 |
| `PUSH` / `H5` / `SCAN` | 推送、网页、扫码 | 接入方调用时传 |

外部打开会上报 `link_open {source, page}`，目标页的 `page_view` 带 `source`。

```kotlin
Router.openUrl(scanText, LinkSource.SCAN)                 // Kuikly 页面
PageStack.openLink(context, url, "push")                  // Android 推送点击回调
[[KRPageStack shared] openLink:url source:@"push"];       // iOS didReceiveNotificationResponse
PageStack.openLink(url, 'push')                           // 鸿蒙：onCreate / onNewWant 里读 want.parameters 中的链接
```
推送点击时先由系统把 App 切到前台；Android 的 `openLink` 会自己切前台 / 启动主页。

### 接入域名
`app.example.com` 是占位，替换时一起改：

1. 共享层：`ui/router/Pages.kt` 的 `LINK_HOST`。分享地址用 `AppRoutes.shareUrl("/post/1")` 生成，会跟着一起变；网页端也要有对应的页面，给没装 App 的人看。
2. Android：`AndroidManifest.xml` 里 `DeepLinkActivity` 的 `android:host`；在 `https://<域名>/.well-known/assetlinks.json` 放包名 `com.carai.app.android` 与签名证书 SHA-256。验证：`adb shell pm get-app-links com.carai.app.android`。
3. iOS：Xcode → Signing & Capabilities 加 Associated Domains `applinks:<域名>`（需要付费开发者账号，所以工程里没有预置）；在 `https://<域名>/.well-known/apple-app-site-association` 放 `appID = <TeamID>.<BundleID>` 与 path。AppDelegate 已处理 `continueUserActivity`。
4. 鸿蒙：`module.json5` 里 https skill 的 `host`；AppGallery Connect 开通 App Linking，并在 `https://<域名>/.well-known/applinking.json` 放 appIdentifier。

改 scheme：`AppRouter(scheme)`（`CoreGraph`）、Android Manifest、iOS `Info.plist` 的 `CFBundleURLTypes`、鸿蒙 `module.json5`。

调试命令：
```bash
adb shell am start -a android.intent.action.VIEW -d "carai://post_detail?id=1"
xcrun simctl openurl booted "carai://post_detail?id=1"
hdc shell aa start -U "carai://post_detail?id=1"
```

## 原生落地
页面栈的真相在宿主，因为手势返回、返回键、原生页面自己关闭都发生在那里。共享层发指令（`KRSystemModule.navigate`），宿主一次改完栈后用 `router.sync` 回报；协议见 [bridge](bridge.md#页面栈协议)，规则唯一定义在 `core/router/RouteStack.kt`。

| 端 | 页面栈 | 新增原生页面 | 外部链接入口 |
|---|---|---|---|
| Android | `host/PageStack.kt`（Activity 栈） | `intentFor` 加分支，Activity 继承 `RouteActivity`，不导出 | `DeepLinkActivity` |
| iOS | `Host/KRPageStack.m`（UINavigationController） | `controllerForPage:params:` 加分支 | `AppDelegate` |
| 鸿蒙 | `kuikly/PageStack.ets`（系统 router，最多 32 层） | `urlOf` 加分支，`main_pages.json` 登记，复制 `NativeDemo.ets` 的 `pageTransition` | `EntryAbility` |

- `native/app_settings` 打开系统设置，不进入页面栈。
- Android 只有 `MainActivity`（固定主页）和 `DeepLinkActivity` 导出，外部 App 不能绕过路由打开内部页面。
- 原生页面返回用 `AppHost.call("router.back", {result})`；直接 `finish()` / pop 也能被感知，此时等结果的一方得到 `null`。

## 测试
`RouterStackTest`（栈、结果、连点、链接时机）、`DeepLinksTest`、`RouterRequirementTest`、`CarAppTest`（业务规则）；Android 真实 Activity 栈：`androidApp/src/test/.../route/PageStackTest.kt`。单测用 `RecordingNavigator`，`attach(router)` 后会像宿主一样回报栈。
