# 网页（H5）能力

**职责**：在 App 里打开网页，并让网页调用 App 的能力。任何域名都能打开，但不同域名、不同入口能用的方法不同。

**位置**：`core.web`（登记表、规则、桥，纯 Kotlin）· `domain.web`（域名表、入口、各模块的方法）· uikit `WebContainer` · 页面 `Pages.WEB`。底层视图和 URL 安全规则见 [native-view.md](native-view.md)。

## 设计

打开网页的地方**只给地址和入口名**，不传回调（页面参数是 JSON 字符串，也传不了函数）：

```
模块登记方法 WebModule ──┐
域名规则 WebSites ───────┼─► WebApi ─► WebBridge（每个网页一个）◄─► 网页里的 window.carai
入口 WebScenes ──────────┘
可用方法 = 域名允许的范围 ∩ 入口允许的范围
```

## 打开网页

```kotlin
Router.openWeb("https://h5.example.com/act", title = "活动", scene = WebScenes.ACTIVITY.id)
val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)          // 服务端下发的链接
val result = Router.pushForResult<String>(Pages.WEB, mapOf("url" to url))   // 网页 page.close({result}) 传回的 JSON
WebContainer(graph.web, url, Modifier.height(400.dp))              // 嵌在页面里
```

| 入口 | 范围 | 说明 |
|---|---|---|
| 不传 | 看域名 | |
| `ACTIVITY` | 看域名 | 右上角有分享 |
| `DOCUMENT` `USER_CONTENT` | 只有 basic | 协议；帖子里别人发的链接 |
| `MESSAGE` | 看域名 | 不认识的网站先问用户 |
| `SCAN` | basic + device | 先问用户；自家网站也拿不到登录态 |

入口名写错时按只有 basic 处理。

## 域名规则

`domain/web/AppWeb.kt` 的 `WebSites.default`，从上到下取第一条匹配的（含子域名），最后一条 `hosts` 为空表示其他所有网站。
远程配置 `web_sites` 可以整表替换，不发版就能封禁一个域名（`blocked = true`）。**现在的域名是占位的，接入时替换。**

| 范围 | 内容 |
|---|---|
| `basic` | 提示、关闭、标题、离开前确认、分享、复制、主题 / 语言 / 网络 / 前后台事件 |
| `device` | 定位、扫码、拨号（系统授权框照常出现） |
| `account` | 昵称头像、登录、登录票据、选图上传（`media.uploadImages`，只返回上传后的地址） |
| `vehicle` | 车辆信息和车况，只读；没有控车方法 |
| `app` | 打开任意页面、埋点 |

## 网页一侧

```js
function start() {
  carai.call('app.info').then(r => console.log(r.platform, r.dark))
  const off = carai.on('theme', e => document.body.classList.toggle('dark', e.dark))   // 先收到当前值；off() 取消
  if (carai.has('account.ticket')) { /* 按有没有权限决定显示什么 */ }
}
window.carai ? start() : window.addEventListener('caraiready', start)   // App 在加载过程中注入，要等它就绪
```

**有没提交的内容**：`carai.call('page.confirmLeave', {message: '报名信息还没有提交'})`，用户按返回或关闭时 App 先弹框问；提交后传空串取消。网页重新加载或跳走后自动作废，网页自己调 `page.close` 不会问。
嵌在页面里时由页面决定：返回前调 `state.confirmLeave(overlay)`，返回 true 再离开。

失败时 Promise 被拒绝，错误对象有 `code` 和 `message`：`not_available`（没有这个方法或没权限）、`invalid_params`、`unauthorized`、`permission_denied`、`cancelled`、`too_many_calls`、`error` 等。
所有方法和说明在工具箱「网页容器」里可以逐个点着试；代码在 `domain/web/AppWebModules.kt`。

**给网页同事的文件**（`docs/web-sdk/`，复制到网页工程里用）：
- `carai.d.ts`：全部方法、参数、返回值和事件的 TypeScript 声明。
- `carai-mock.js`：在普通浏览器里模拟 `window.carai`，不装 App 也能开发。可以改返回值、模拟失败、触发事件、模拟权限少的入口；在 App 里打开时自动不生效。只在开发环境引入。

**登录**：网页拿不到令牌。`account.ticket` 返回一次性票据，网页交给自己的服务端换登录态。后端 `POST /auth/web-ticket {origin}` 要保证：60 秒内有效、只能用一次、只能由申请时的域名兑换。未登录时先 `account.login`，再用 `session` 事件等结果。

## 联调

「我的 → 调试面板 → 网页联调」（仅调试包）：输入网址、选入口，直接看最终地址、命中哪条域名规则、能用哪些方法。
「最近调用」列出方法名和结果。网页收到的 `not_available` 不说明原因，这里会写是「没有登记这个名字」还是「没有权限，需要 account」。只记在内存里，不记参数和返回值。

## 加一个方法

```kotlin
class OrderWebModule(private val orders: OrderRepository) : WebModule {
    override val methods = listOf(
        WebMethod("order.detail", WebScopes.ACCOUNT, "订单详情：{id}") { c -> orders.detail(c.params.str("id")).map { mapOf("status" to it.status) } },
    )
}
```

1. 在本模块 `XxxGraph` 的 `webModules` 里登记（不属于任何业务的写在 `AppGraph.web`）；名字重复启动就报错。
2. 同时更新 `docs/web-sdk/` 的两个文件，再改 `WebTest` 里的清单（登记的方法变了它会失败，提醒你更新）。
3. 返回 `AppResult`、Map、List、基础类型或 Unit；要告诉网页原因时抛 `WebCallException(code, message)`，其他异常网页只看到「调用失败」。
4. 参数不可信：限制长度，编号交给服务端校验。涉及钱和控车的操作不要做成方法，打开 App 页面让用户自己点。
5. 只有某个嵌入页面需要、要用页面状态的方法：`WebContainer(remember { graph.web.extend(module) }, url)`，不影响其他网页。

## 拦截器

`graph.web.addOpenInterceptor { url, site, scene -> Proceed / Rewrite(url) / Block(原因) }`：打开前。现有：http 升级为 https、追加 `query` 参数。
`graph.web.addCallInterceptor { call -> null 或 AppError }`：每次调用前。现有：记录面包屑。

## 安全

- 每个来源一个随机凭证，注入主页面后随调用带回。iframe 能看到 `CarAI.postMessage`，但读不到凭证，消息直接丢弃。
- 注入、回复、事件都在脚本里再核对一次 `location.origin`：网页刚好跳走时，数据不会落到别的网站。
- 跳到别的域名后，权限按新域名重新计算，订阅停止，旧凭证失效；跳到被封禁的域名会停止加载。
- 每个网页每秒最多 50 次调用，单条消息最大 512 KB。页面不在前台时不能弹提示、不能关闭页面。
- 不是自家的网站在标题下显示域名。

## 测试

`WebBridgeTest`（权限、凭证、事件、拦截器、限频）、`WebTest`（域名表、打开规则、票据）、方法清单变化时提醒更新 `docs/web-sdk/`。注入的脚本在桌面 Chromium 里手工验证过；三端 WebView 里的表现要在真机上确认：工具箱 → 网页容器。
