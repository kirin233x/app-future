# 通知与推送 `core.notify`

## 职责
本地通知、通知权限、桌面角标、推送令牌。推送内容由系统 / 厂商 SDK 直接展示，点击后走路由的外部链接校验（来源 `push`，只能打开 `exported = true` 的页面）。

## 入口
`core.notifications: Notifications`（原生 `KRPushModule`）；令牌登记 `domain.push.PushRegistrar`，由 `AppGraph.startBackground` 自动运行。

## 对外接口
| 方法 | 说明 |
|---|---|
| `isAllowed()` / `requestPermission()` | 系统的授权弹窗只有一次机会，在用户能理解用途时再申请 |
| `shouldGuide(nowMs)` | 是否该引导用户开启通知，7 天内最多一次 |
| `show(LocalNotification(id, title, body, channel, link))` | 相同 id 覆盖；`link` 是点击后打开的 `carai://` 链接 |
| `cancel(id)` / `cancelAll()` / `setBadge(count)` | Android 角标由桌面决定，默认不处理 |
| `refreshToken()` / `token: StateFlow` | 没接推送 SDK 时失败，code = `not_configured` |

分类 `NotifyChannel`：`VEHICLE`（有声横幅）、`SERVICE`、`MARKETING`（静默）。新增分类时三端宿主里的渠道名一起加；渠道建好后重要程度不能改，要改就换 id。

```kotlin
core.notifications.show(LocalNotification("cmd-$id", "车辆已锁好", "点击查看车况", NotifyChannel.VEHICLE, "carai://home?tab=car"))
```

## 接入远程推送
| 端 | 要做的事 |
|---|---|
| Android | 选一家推送 SDK，实现 `PushAdapter` 并在 `MainApplication` 里 `KRPushModule.adapter = ...` |
| iOS | Xcode → Signing & Capabilities 添加 Push Notifications；推送内容用 `link` 字段带跳转链接 |
| 鸿蒙 | AppGallery Connect 开通 Push Kit，在 `module.json5` 配置 `client_id`；推送的点击动作选「打开应用指定页面」，`uri` 填跳转链接 |
| 服务端 | `POST /push/bind {provider, token}`：登录、登出、换账号、令牌更换都会调用，以请求的登录态决定令牌归谁，未登录即解绑 |

隐私协议同意之前不会注册推送。

## 测试
`FakeNotificationService`；`PlatformExtTest`、`SessionSecurityTest`。
