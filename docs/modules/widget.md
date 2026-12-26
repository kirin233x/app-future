# 桌面小组件 `core.homeWidgets`

## 职责
桌面上的「车况」小组件：续航、电量、是否上锁、更新时间，点一下打开爱车页。三端都是原生小组件，文字由共享层拼好，原生只管画。

## 怎么工作
```
VehicleWidget（domain）── 拼好文字 ──▶ core.homeWidgets.update("vehicle", 内容)
                                         │ KRWidgetModule：存起来 + 通知系统刷新
          Android 桌面小组件 ◀────────────┼────────────▶ iOS WidgetKit / 鸿蒙服务卡片（读存好的内容）
```
| | App 在运行 | App 没在运行 |
|---|---|---|
| Android | 车况一变就更新 | 系统每 30 分钟叫醒一次（系统允许的最短间隔），拉一次车况再更新 |
| iOS | 同上 | 不更新，显示上次的内容和更新时间 |
| 鸿蒙 | 同上 | 同 iOS |

iOS 和鸿蒙的小组件运行在系统单独拉起的进程里，内存和时间限制都很严，跑不了共享层，所以只读 App 存好的内容。要在 App 没运行时也更新，得由服务端推送（iOS 静默推送拉起 App、鸿蒙 Push Kit 的卡片刷新消息），接推送 SDK 时再做。

## 后台只初始化用得到的
Android 刷新时可能要先拉起 App 进程。`VehicleWidgetProvider` 先调 `AppHost.launch("widget")`，再调接口 `widget.refresh`：
- 只执行 `PROCESS` 阶段（崩溃监控、系统状态），推送、长连接、网页内核、远程配置都不启动。
- 只发两个请求：车库、车况。没登录、没同意隐私协议时一个都不发。
- 8 秒内没完成就放弃，保留旧内容。

`AppStartupTest.refreshingTheWidgetOnlyAsksForTheCar` 盯着这几条，以后有人加了多余的后台任务会失败。

iOS 和鸿蒙的小组件根本不启动 App，也就没有这个问题。

## 内容 `HomeWidgetContent`
标题、大数字 + 单位、进度条 + 文字、状态、底部说明、提示（没数据时居中显示）、点击链接。它是通用模板，不是车况专用的。
退出登录后立即换成「登录后查看车况」，不留车辆信息。小组件里不放车牌、位置，桌面别人也看得到。

## 加一个新的小组件
内容能套进这个模板时：
1. domain 写一个类似 `VehicleWidget` 的类，换一个 id，在本模块 `XxxGraph.startupTasks` 登记持续更新的任务。
2. Android：`HomeWidgets.providers` 加一行，写 Provider（参考 `VehicleWidgetProvider`），`AndroidManifest.xml` 和 `res/xml` 各加一份。
3. iOS：`CarWidget.swift` 加一个 `Widget`，放进 `CarWidgets`。
4. 鸿蒙：`form_config.json` 加一项，写卡片页面（参考 `VehicleCard.ets`）。

需要单独样式时，第 2～4 步里换自己的布局。

## 各端文件
| 端 | 位置 | 数据放在 |
|---|---|---|
| Android | `androidApp/.../widget/HomeWidgets.kt`、`res/layout/widget_status.xml` | SharedPreferences |
| iOS | `iosApp/CarWidget/`（单独的 target） | App Group `group.com.carai.app` |
| 鸿蒙 | `ohosApp/entry/src/main/ets/widget/`、`resources/base/profile/form_config.json` | `filesDir/widgets/` |

## iOS 签名
小组件和 App 共享数据要用 App Group。用 Xcode 自动签名时，两个 target（`iosApp`、`CarWidget`）都要选同一个 Team；改了 App 的 bundle id，要一起改：
- `gen_xcodeproj.rb` 里的两个 `PRODUCT_BUNDLE_IDENTIFIER`（小组件的必须以 App 的开头）
- 两个 `.entitlements`、`KRWidgetCenter.swift`、`CarWidget.swift` 里的 `group.com.carai.app`

小组件一直显示「打开 App 查看车况」，多半是 App Group 没配对。App 升版本号时，`CarWidget/Info.plist` 也要改成一样的。

## 现状
布局里的默认提示和小组件名称只有中文，其余文字跟随 App 语言。小组件上没有控车按钮：误触的后果比较严重，要做时先定好验证方式。

## 测试
`VehicleWidgetTest`（跟随车况、语言、退出登录）、`AppStartupTest`（后台只做这么多）、`HomeWidgetsTest`（Android 布局）。单测里用 `FakeHomeWidgetService`。
