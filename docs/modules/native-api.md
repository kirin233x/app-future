# 原生页面接口 `core.bridge.NativeApi` + `domain.host.NativeEndpoints`

## 职责
给**原生页面**（iOS ObjC / Swift、鸿蒙 ArkTS、Android 原生页面）调用共享逻辑的 JSON 接口。原生页面和 Kuikly 页面共用同一个 `AppGraph`。用法和架构见 [../guide/native-page.md](../guide/native-page.md)。

## 入口
| 端 | 入口 |
|---|---|
| Kotlin（宿主侧） | `com.carai.app.host.AppHost`：`start(host, configJson)`、`call(api, paramsJson, cb)`、`subscribe(topic, cb): Int`、`cancel(id)` |
| Android | 直接用 `AppRuntime.graph`（类型化 API），或 `AppHost.call` |
| iOS | `KRAppApi call:params:completion:` / `subscribe:handler:` / `cancel:`（`iosApp/iosApp/Host/KRNativeHost.h`） |
| 鸿蒙 | `AppHost.call(api, params): Promise<ApiResult>` / `subscribe(topic, handler)` / `cancel(id)`（`ets/kuikly/host/AppHost.ets`） |

## 回复格式
- `call`：回调**一次**，`{ok:true, data}` 或 `{ok:false, code, message}`。
- `subscribe`：立即推送一次当前值 `{ok:true, data}`，之后每次变化再推（相同值去重）；返回订阅 ID，页面销毁时 `cancel`。未知主题返回 0，并回调一次错误。
- 回调都在主线程。

## 接口
| 接口 | 参数 | data |
|---|---|---|
| `app.info` | — | `{platform, osVersion, appVersion, deviceModel, versionCode, brand, channel, debug, apis[], topics[]}` |
| `session.get` | — | 会话或 `null`（见下） |
| `auth.sendCode` | `{phone}` | — |
| `auth.login` | `{phone, code}` | 会话 |
| `auth.logout` | — | — |
| `env.get` | — | `{id, name, apiBaseUrl, switchable, all:[{id, name, apiBaseUrl}]}` |
| `env.switch` | `{id}` | 同 `env.get`；release 包返回 `env_locked`；切换后会登出 |
| `theme.get` | — | `{mode: system\|light\|dark, dark}` |
| `theme.set` | `{mode}` | — |
| `i18n.get` | — | `{language}`：App 实际使用的语言（`zh-Hans` / `en`） |
| `crash.import` | — | — 原生写完崩溃文件后调用，立即入库 |
| `crash.breadcrumb` | `{type, message}` | — 原生页面补充崩溃轨迹 |
| `tracker.track` | `{name, params?}` | — |
| `tracker.click` | `{id, params?}` | — |
| `tracker.pageView` | `{page}` | — |
| `tracker.pageLeave` | `{page, durationMs}` | — |
| `router.push` / `router.replace` | `{page, params?, transition?}` | 是否打开（bool）。走拦截器与前置条件，不满足时先跳引导页；`transition`: slide\|bottom\|fade\|none |
| `router.pushForResult` | 同上 | 目标页返回的结果；用户直接返回时为 `null`。页面关闭后才回调 |
| `router.back` | `{result?}` | — `result` 交给 pushForResult 的发起方 |
| `router.backTo` | `{delta}` 或 `{page}` | `{page}` 时返回是否在栈里 |
| `router.toMain` | `{tab?}` | — 清掉主页之上的页面并切 Tab |
| `router.openUrl` | `{url, source?}` | 是否处理（bool）。`source`: link\|push\|h5\|scan，缺省为 App 内部；外部得到的链接必须传 |
| `router.sync` | `{ack, entries}` | — 宿主页面栈专用，业务不要调用（见 [bridge](bridge.md#页面栈协议)） |
| `widget.refresh` | — | — 拉一次车况并更新桌面小组件，见 [widget](widget.md) |
| `kv.get` | `{key, id?}` | 字符串或 `null`（`id` 缺省为 `KvIds.DEFAULT`） |
| `kv.put` | `{key, value, id?}` | — |
| `kv.remove` | `{key, id?}` | — |

会话：`{userId, nickname, phone(脱敏), avatar, expiresAtMillis}`，**不含 token**。

## 主题（subscribe）
| 主题 | 推送的 data |
|---|---|
| `session` | 会话或 `null`（未登录） |
| `env` | 同 `env.get` |
| `theme` | 同 `theme.get` |
| `i18n` | 同 `i18n.get` |

## 错误码
| code | 含义 |
|---|---|
| `not_found` | 未知接口 / 主题 |
| `not_started` | `AppHost.start` 还没调用 |
| `invalid_params` | 缺少必填参数 |
| `network` | 网络不可用 / 超时 |
| `http_<status>` | HTTP 错误，如 `http_500` |
| `business_<code>` | 后端业务错误码 |
| `unauthorized` | 未登录 / 登录失效（已自动登出） |
| `parse` / `validation` / `permission_denied` / `cancelled` / `unknown` | 对应 `AppError` |
| `env_locked` | 当前包不允许切换环境 |
| `error` | 其它异常 |
| 其它 | `AppError.Platform` 的原生错误码（如定位的 `timeout`） |

`message` 是可以直接展示给用户的文案（`AppError.userMessage`）。

## 新增接口
在 `NativeEndpoints.register` 里 `api.register("xxx") { p -> ... }` / `api.topic("xxx") { flow }`，见 [native-page.md 第 4 节](../guide/native-page.md#4-新增一个接口)。

## 测试
`shared-domain/src/commonTest/.../NativeApiTest.kt`：`NativeApi()` + `NativeEndpoints.register(api, AppGraph(CoreGraph.forTest(...), AppConfig()))`，`api.scope` 设成测试调度器上的 scope，直接调 `call / subscribe` 断言回复 JSON。
