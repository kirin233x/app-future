# 登录态 `domain.session` `domain.auth`

## 职责
全 App 唯一的登录状态：登录、退出、令牌续期，以及等结果时换了账号怎么办。协议授权见 [business](business.md)，需要登录才能打开的页面见 [router](router.md)。

## 入口
| 要做什么 | 用 |
|---|---|
| 界面显示登录状态 | `graph.sessionManager.state.collectAsState()`，不在页面里另存一份 |
| 现在登录了没有 | `graph.sessionManager.isLoggedIn`、`current?.user` |
| 页面要登录才能进 | 路由表写 `requires = setOf(LoginRequired)`，不自己判断 |
| 按钮要登录才能点 | `if (Router.ensure(LoginRequired)) { … }` |
| 登录、退出、发验证码 | `graph.login(phone, code)`、`graph.logout()`、`graph.sendSmsCode(phone)` |
| 注销账号 | `graph.deleteAccount(ticket)`，先用 [敏感操作验证](verify.md) 拿到 `ticket` |

业务模块里从 `ModuleContext` 拿 `ctx.session`，是同一个对象。

## 对外接口 `SessionManager`
| 接口 | 说明 |
|---|---|
| `state: StateFlow<Session?>` | 登录态，`null` 是没登录 |
| `current` / `isLoggedIn` / `token` | 已经彻底过期的按没登录算 |
| `loginId` | 第几次登录。续期、改资料不变；重新登录就变，同一个账号也算 |
| `sameLogin { … }` | 里面的请求只用发起时的那次登录；期间换了账号，没发的不再发，发出去的结果作废，返回 `AppError.Unauthorized` |
| `savedOnDevice: StateFlow<Boolean>` | `false` 是系统安全存储不可用，只在本次运行有效，界面要告诉用户 |
| `lastLogoutReason` | `USER` / `EXPIRED` / `UNAUTHORIZED` / `ENV_CHANGED` |

## 用法示例
写操作成功后要通知别处，或接着发下一个请求时，一定包在 `sameLogin` 里：
```kotlin
session.sameLogin { repo.cancel(id) }.onSuccess { events.post(OrderChanged(it)) }
```
只读请求不用包：`rememberResource`、`Paginator` 随页面取消。写进全局状态的，见 [network](network.md) 的「旧响应晚到」。

## 令牌
- 只存在系统安全存储（`core.secure`）。写不进去时不落盘，下次启动重新登录。
- `AuthInterceptor` 自动带上令牌，只发给业务域名；快过期或收到 401 时换新后重发一次，几个请求同时遇到只换一次，换不到才退出。业务代码不处理 401。

## 换账号时
- 属于账号的数据放 `core.accounts.current`，换账号自动换一份，注销时整个清空，见 [storage](storage.md)。
- 全局状态要在登录变化时清空，写法见 `VehicleManager.kt`。

## 测试
`AuthTest`、`SessionSecurityTest`、`SessionSwitchTest`、`AccountSwitchTest`、`AccountIsolationTest`、`DeleteAccountTest`。这部分是[锁住的](../RULES.md)，改之前先问。
