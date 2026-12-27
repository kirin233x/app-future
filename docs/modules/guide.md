# 新功能引导与红点 `AppGuide` / `graph.badges`

## 引导
周围变暗、逐个介绍组件。写在页面里，锚点挂到要介绍的组件上：
```kotlin
val assistant = rememberOverlayAnchor()
AppIconButton(AppIcons.SPARKLE, i18n("common_assistant"), Modifier.overlayAnchor(assistant)) { … }
AppGuide("car.header", ready = status != null, steps = listOf(GuideStep(assistant, i18n("common_assistant"), i18n("car_guide_assistant_hint"))))
```
- **什么时候出现**：`ready` 为 true、所在 Tab 被选中、开屏和其他弹窗都关了以后。和其他弹窗一样排队（`NOTICE` 级，在活动弹窗前面）。
- **出现几次**：同一个账号、同一个 `version` 只出现一次；一次启动最多出现一个引导。一出现就算看过，中途退出不会再拦用户。内容改了想让大家再看一遍，`version` 加一。
- **组件不在屏幕里**：跳过这一步；一个都不在就不出现，也不算看过，下次再试。
- 点空白处和返回键等于「下一步」，「跳过」直接结束。折叠、旋转后重新找位置，从第一步开始。
- 帮助页里重看：`overlay.guide(steps)`，不看记录。

现在用在爱车页顶部（切换车辆、助手）。

## 红点
位置用路径表示，登记在 `domain/AppBadges.kt`。上级的角标由下面所有位置算出来，不用自己维护：

| 位置 | 来源 |
|---|---|
| `me`「我的」Tab | 下面两项汇总；没登录时是红点 |
| `me/messages` | 消息未读数 `messageApi.unread` |
| `me/assistant` | 新功能，打开过助手就消失 |

```kotlin
count("me/messages", graph.messageApi.unread)   // 数字，直接跟着业务的数据走，不另存一份
news("me/assistant")                            // 新功能红点，version 加一重新出现
graph.badges.opened(AppBadges.ASSISTANT)        // 在目标页面里调，从哪个入口进来都算
val badge by remember { graph.badges.of(AppBadges.ME) }.collectAsState(BadgeValue())   // badge.text 传给组件
```
- 有数字显示数字，没有数字但有新功能显示红点。
- 同一个位置再登记一次是替换，不会重复计数。
- 换账号时未读数清零、新功能按新账号的记录重新算。

## 存储与测试
看过的记录在 `core.seen`（`SeenRecords`，按账号分开），「清除缓存」不影响。单测 `BadgeTreeTest`；真实首页的引导在 `PagePreviewTest.guideShowsOnce`。
