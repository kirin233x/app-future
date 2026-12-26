# 分享 `overlay.share` / `core.share`

## 职责
弹出分享面板，把链接或图片分享到微信、朋友圈、微博、抖音、小红书、App 私信、系统分享面板，或复制链接、保存图片、生成海报。

页面只用 `overlay.share`：
```kotlin
scope.launch { overlay.share(ShareContent.Link(url, title, description, imageUrl)) }   // 带「生成海报」
scope.launch { overlay.share(ShareContent.Image(path)) }                               // 本地图片
```
`url` 用 `AppRoutes.shareUrl("/post/1")` 生成，装了 App 的人点开直接到对应页面（[router](router.md)）。

## 渠道
面板**只显示能用的渠道**，不会出现点了没反应的图标。

| 渠道 | 现状 | 什么时候显示 |
|---|---|---|
| 复制链接 / 保存图片 | 可用 | 分享链接 / 分享图片时 |
| 系统（面板里叫「更多」） | 可用 | 一直显示 |
| 微信、朋友圈、微博、抖音、小红书 | 没接 SDK | 登记了 `ShareAdapter` 并且装了对应 App |
| 私信 `IM` | App 还没有聊天功能 | 给 `core.share.imHandler` 赋值后 |

直接调 `core.share.share(渠道, 内容)` 分享到没接的渠道，返回 `code = "unsupported"`。

## 接入一个渠道
以微信为例，前提是在微信开放平台注册应用、拿到 AppID。加 SDK 属于新增依赖，要先和负责人确认。
1. 三端各写一个 `ShareAdapter`：`channels()` 返回 `["wechat", "wechat_timeline"]`（没装微信时返回空），`share()` 调 SDK。
   | 端 | 接口 | 登记 |
   |---|---|---|
   | Android | `ShareAdapter`（`module/KRShareModule.kt`） | `KRShareModule.adapters += WeChatShare()` |
   | iOS | `KRShareAdapter`（`KRShareModule.h`） | `[KRShareModule addAdapter:[WeChatShare new]]` |
   | 鸿蒙 | `ShareAdapter`（`KRShareModule.ets`） | `KRShareModule.adapters.push(new WeChatShare())` |
2. SDK 初始化写在三端 `KRSystemModule.initSdk`，再加一个 `needsPrivacy = true` 的启动任务（[startup](startup.md)）；初始化成功后登记 adapter。
3. 平台要求的配置：Android `WXEntryActivity` 和 `<queries>` 包名，iOS URL Scheme、`LSApplicationQueriesSchemes`、Universal Link，鸿蒙 `querySchemes`。
4. 注意缩略图大小（微信限制 32 KB 左右），adapter 里自己下载和压缩。

AppID 不是密钥可以写进代码，**AppSecret 只能放服务端**。

## 海报
「生成海报」会先下载图片，再把 `SharePoster` 存成 PNG。要做别的样式（邀请卡、行程总结）时自己写组件：
```kotlin
val snapshot = rememberSnapshotState()
InviteCard(Modifier.snapshotTarget(snapshot))
snapshot.capture(core).onSuccess { path -> overlay.share(ShareContent.Image(path)) }
```
- 那块界面必须已经显示出来；里面的网络图片要先下载成 `file://`，否则 Android 上存不下来。
- 海报用固定的浅色，不跟随深色模式。
- 图片放在 `cacheDir/share`，过期自动清理。

## 注意
- 微信等不告诉 App 用户有没有真的发出去，所以不提示「分享成功」，也不要按分享结果发奖励（微信禁止诱导分享）。
- 网页里的 `system.share` 走系统分享面板。

## 测试
`FakeShareService`；`ShareTest`。海报存图要在真机上看。
