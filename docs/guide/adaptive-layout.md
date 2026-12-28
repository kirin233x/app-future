# 大屏与折叠屏适配

一句话原则：**只看窗口，不看机型**。折叠、旋转、分屏、小窗都只是窗口尺寸变了，页面按 `LocalWindowInfo` 排版即可。

## 要覆盖的设备（逻辑像素，约值）

| 设备 | 窗口 | 布局 |
|---|---|---|
| 普通手机 | 393 × 852 | 底部导航、单栏 |
| iPhone Duo 合上 | 466 × 678 | 底部导航、单栏；比普通手机宽而矮，首屏内容要紧凑 |
| iPhone Duo 展开 | 890 × 626 | 侧边导航、双栏；天然横屏，状态栏可能在侧边 |
| 书本式折叠屏展开 | 700 × 800 | 侧边导航、单栏（内容限宽） |
| 小折叠（上下翻盖） | 与手机相同 | 半开立在桌上时上下分区 |
| 平板 | 1280 × 800 | 侧边导航、双栏 |
| 手机横屏 / 分屏 | 高度 < 480 | 侧边导航，把高度留给内容 |

## 已经自动处理的

- 折叠、旋转、分屏时**页面不重建**，滚动位置、输入内容、Tab 状态都保留。
- `TabScaffold`：宽屏自动换侧边导航（`NavRail`），单独的圆钮（`action`）放在最下面，横屏放不下时跟在各项后面。
- `SplitLayout`：半折叠时沿折痕分栏。
- `PagingStaggeredGrid`：按宽度加列。
- 弹窗、底部面板、提示条：宽屏上限宽居中。
- `topInset` / `bottomInset` 会更新；左右安全区（横屏刘海、侧边状态栏）由 `BasePage` 整页让开。
- 方向：普通手机锁竖屏，窗口短边 ≥ 600 可任意旋转，三端一致。

## 写页面时要做的

```kotlin
// 1. 单列内容（设置、表单、详情）限宽居中，空白处也能滑动
LazyColumn(contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp)) { … }

// 2. 列表 + 详情
val split = LocalWindowInfo.current.canSplit
SplitLayout(showDetail = false, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = { … }, detail = { … })

// 3. 半折叠立在桌上：画面在上、操作在下
TabletopLayout(top = { AppVideo(url) }, bottom = { Controls() })
```

规则：
- 详情内容抽成可嵌入的 Composable（参考 `community/PostDetailPage.kt` 的 `PostDetail`），独立页面和右栏共用。
- 折起来时，右栏正在看的内容要接着打开成独立页面，不能让用户找不到（参考 `CommunityTab`）。
- 切换布局时不要换掉整棵树（`if (wide) A() else B()` 会丢状态），改边距、改位置即可。
- 按钮、文字不跨折痕：用 `splitAt` / `foldAt`，不要自己算一半。
- 不要在 `remember` 里缓存 `topInset`、窗口宽高。
- 循环动画、轮询要看 `LocalTabActive`：没选中的 Tab 仍在组合里。

## `WindowInfo` 接口（`core.window`）

| 成员 | 说明 |
|---|---|
| `widthDp` / `heightDp` | 当前可用尺寸（Tab 内容区已扣掉侧边导航） |
| `widthClass` / `heightClass` | 宽 600 / 840、高 480 / 900 三档 |
| `hinge` | `NONE / CLOSED / HALF_OPEN / OPEN` |
| `posture` | `FLAT / TABLETOP / BOOK` |
| `crease` / `occlusions` | 折痕区域 / 被摄像头等挡住的区域 |
| `navPlacement` / `canSplit` | 导航放哪、能不能双栏 |
| `splitAt(ratio)` / `foldAt()` | 避开折痕的左右 / 上下分界 |
| `sidePadding(maxContent)` | 限宽后的左右边距 |

## 三端数据来源

| | 尺寸 / 安全区 | 铰链状态 | 折痕位置 |
|---|---|---|---|
| Android | Kuikly（manifest 声明了 `configChanges`，不重建） | `host/FoldObserver.kt`（Jetpack WindowManager） | 同左 |
| iOS | Kuikly | Kuikly（iOS 27.1+ 的铰链接口） | Kuikly（保留区域） |
| 鸿蒙 | Kuikly | Kuikly（API 12+） | `kuikly/FoldObserver.ets` |

宿主通过页面事件 `caraiFoldChanged` 上报 `{state: none|closed|half|open, x, y, width, height}`，由 uikit 的 `HostFold` 解析。

iOS 另有两点：
- 用 iOS 27 SDK 构建必须采用 Scene 生命周期，已迁移到 `SceneDelegate`。三方 SDK 要求转发的 `openURL` / `continueUserActivity` 也要写在那里。
- 没有自动黑边兼容，页面一定会按真实尺寸显示，所以每个新页面都要在宽屏上看一眼。

## 验收

```bash
SIZE=890x626 scripts/preview.sh 'home?tab=community'
scripts/preview.sh 'home?tab=car size:890x626 shot:open size:466x678 shot:closed fold:half,0,330,466,20 shot:half'
```

至少看：393×852、466×678、890×626，以及展开 → 折叠来回一次。工具箱「折叠屏与大屏」可以在真机上看当前窗口数据，并模拟各种设备。
