# 无障碍（读屏、大字、减弱动效）

## 写界面时要做的
1. **有文字的按钮**什么都不用写，会自动读里面的文字，角色是「按钮」。
2. **只有图标的按钮**写名称，放在点击前面：
   ```kotlin
   Modifier.a11y(i18n("ui_close")).throttleClick { … }
   ```
   `AppIconButton`、`TopBarAction`、`ActionButton`、`Fab` 的名称参数已经接好，传对就行。
3. **只靠颜色区分的状态**要说出来：选中传 `a11y(selected = on)`，开关等传 `state = "已开启"`。状态变化会自动播报。
4. **开关和文字分开放**时传 `AppSwitch(label = ..)`；整行都能点的用 `SwitchItem`。
5. 点击区不小于 `AppDimens.touchTarget`。画得小的控件用 `Modifier.touchTarget { throttleClick(…) }` 只扩大点击范围，不改布局；挨得很近的几个控件不要用，扩大的部分会重叠。
6. 不要用 `pointerInput` 自己做按钮；一定要做时补 `a11y(名称, role = Role.Button)`。

弹窗、面板、引导打开时，读屏只能读到最上面一层，焦点自动移到标题；关闭后焦点回到刚才点的按钮。没选中的 Tab 也读不到。这些由 `OverlayHost`、`TabScaffold` 统一处理，页面不用写。加载遮罩和 toast 不挡读屏。

按钮、开关的「处理中」「不可用」由底座组件读出来（`a11yState`）。自己写的开关类按钮，名称里没说开没开时要传 `state`。

## 怎么检查
```bash
scripts/preview.sh 'me a11y' 'settings a11y'     # 列出读屏能看到的每个元素：● 能点，[角色] 名称 大小
FONT=xlarge scripts/preview.sh 'settings'                 # 特大字号
```
出现「没有名称」就是漏写。主要页面由 `AccessibilityTest.everyButtonHasANameAndRole` 自动检查。

## 三端实际传到系统的内容
按 Kuikly 2.32.0 源码核对。**只有 Android 实测过**（JVM 上用系统接口，`AccessibilityTest`）；iOS 只在云端编译，鸿蒙的 ArkTS 和 C++ 还没有编译过，两端都没有真机记录，不能当成已经可用。

| | Android | iOS | 鸿蒙 |
|---|---|---|---|
| 名称、状态 | `contentDescription`，状态拼在名称前面 | `accessibilityLabel` | `NODE_ACCESSIBILITY_TEXT` |
| 角色 | 按钮、文本、图片、勾选框 | 按钮、文本、图片 | 同 Android |
| 状态变化播报 | 有 | 有 | 有 |
| 读屏是否打开，中途变化 | `TouchExplorationStateChangeListener` | `VoiceOverStatusDidChange` | `touchGuideStateChange`。Kuikly 在鸿蒙上不提供这个状态，**以前名称、角色、焦点都没有发给系统**；现在由 `KRSystemModule.observe` 的 `screenReader` 补上 |
| 读不到被弹窗盖住的内容 | `NO_HIDE_DESCENDANTS`，已实测 | `accessibilityElementsHidden`，待真机 | `NODE_ACCESSIBILITY_MODE`，待真机 |
| 弹窗焦点进入、返回 | 有，已实测 | 有（依赖系统通知，待真机） | 有（`requestFocusForAccessibility`，待真机） |
| 减弱动效、大字号 | 跟随系统，也能在设置里改 | 同左 | 同左 |

## 框架限制和替代办法
| 限制 | 影响 | 现在的办法 |
|---|---|---|
| 没有「开关」「标签页」角色 | `Role.Switch` 会被读成普通文字 | 开关用勾选框角色，另外读「已开启 / 未开启」；Tab 是按钮，另外读「已选中」 |
| iOS 上勾选框角色固定带「已选中」 | 没勾的也会读成选中 | iOS 上改用按钮角色，另外读「已勾选 / 未勾选」（`CheckRole`） |
| 小控件的点击范围不会自动扩大到 48dp | 和官方 Compose 不一样，点在边上没反应（`KNode` 漏传 `LocalViewConfiguration`） | `Modifier.touchTarget`；开关、卡片右侧「更多」、点赞、刷新车况已接 |
| 开屏画在页面里面 | 开屏期间仍能读到后面的页面 | 开屏几秒后自己关闭；有「跳过」按钮 |
| 富文本里的链接 | 整段读成一个文本，不能单独选中某个链接 | 重要的链接旁边另放一个按钮（隐私弹窗的协议在下方单独列出） |
| 长按类按钮（长按确认） | 需要双击并按住 | 名称里写明「长按」 |
| 日历格子 | 只读日期数字 | 先读到上方的「2026年12月」 |

## 对比度
标题、正文、次要文字在所有底色上都不低于 WCAG AA 的 4.5:1，由 `PaletteTest` 检查。

还没达到的，改了会影响品牌色，需要设计定：彩色主题包（如经典蓝）的主题色文字在灰底上约 4.3:1，默认的黑白外观没有这个问题；成功（3.0:1）、警告（2.5:1）、危险（3.6:1）的文字在灰底上。这些都同时有图标或文字说明，不只靠颜色。占位文字（2.0:1）按标准也应达到，现在靠输入框标题补充。
