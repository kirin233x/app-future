# 动效规范

工具箱「动效」分组里都有可以点的演示；代码在 `shared-uikit/.../motion/`；用这些组件拼出来的用车场景（行驶、空调、体检、翻卡、扇形菜单、卡片堆）在 `ui/toolbox/catalog/MotionSceneDemos.kt`，可以直接抄。

## 原则

1. **动画要回答一个问题**：东西从哪来、到哪去、操作成功没有、现在在忙什么。回答不了就不加。
2. **快**。界面动画不超过 350 毫秒，用户等着看结果时不能被动画拖住；动画进行中也能点。
3. **进慢出快**。进场 300 毫秒左右，退场 150 毫秒。
4. **一次只让一处最显眼**。列表整体入场时，单个卡片不再加自己的动画。
5. **首次播，滚动不播**。滑动时新出现的内容直接显示。
6. **控车类操作用动画说明进度**：确认 → 下发中 → 结果，三段要看得出区别，并配震动。
7. **尊重「减弱动效」**：系统或 App 设置里打开后，位移、缩放、循环都停，直接显示结果。现成组件都已处理。

## 场景 → 用什么

| 场景 | 用 | 说明 |
|---|---|---|
| 首屏卡片出现 | `Reveal(index, group)` | 错开 40 毫秒，最多 8 级 |
| 步骤 / 登录方式 / 筛选结果切换 | `ContentSwitch(target, forward)` | 前进从右来，后退从左来 |
| 选中、展开、收起、旋转箭头 | `rememberNativeMotion(state).graphicsLayer { … }` | 最常用 |
| 按下 | `Modifier.pressable` | 缩到 0.97 |
| 弹窗、面板、菜单 | 现成浮层组件 | 自带进出场 |
| 数字从 0 涨到目标 | `Statistic` | |
| 数字持续变化（电量、续航、倒计时） | `RollingText` | 每位单独滚 |
| 点赞、收藏 | `BurstIcon` | 只在用户操作时迸发 |
| 输入错误 | `rememberShake()` + `HapticType.ERROR` | |
| 支付 / 绑车 / 下发成功 | `ResultMark` + `HapticType.SUCCESS` | |
| 误触代价大的操作（解锁、后备箱） | `HoldButton` | 代替二次确认弹窗 |
| 正在搜索 / 下发 | `PulseRings` | |
| 充电进度、油量 | `WaveFill` | 流动 = 进行中 |
| 加入购物车 | `FlyLayer` | 落地后数字再加一 |
| 设计师做好的复杂动画（插画、品牌动画） | `AppLottie("lottie/xxx.json")` | 上面的组件做不出来才用；对导出文件的要求见 [native-view](../modules/native-view.md) |
| 自定义循环 | `NativeLoop` | 起点和终点要看起来一样 |
| 加载内容 | `Skeleton`，形状与真实内容一致 | 不要整页转圈 |
| 页面跳转 | 路由转场（右滑 / 底部 / 淡入） | `RouteMeta.transition` |

不要做：背景持续流动、列表项逐个弹跳、超过一处的循环动画、只为好看的延迟。

## 时长与曲线

| | 时长 | 曲线 | 用在 |
|---|---|---|---|
| `MotionCurve.Smooth` | 300 | 快进慢停 | 默认：进场、展开、移动 |
| `MotionCurve.Quick` | 150 | 快进慢停 | 退场、按压、颜色 |
| `MotionCurve.Bouncy` | 360 | 轻微越过再收回 | 用户主动触发的小元素（选中、点赞） |
| `MotionCurve.Linear` | — | 匀速 | 进度、循环 |
| `MotionCurve.Accelerate` | — | 先慢后快 | 飞出屏幕 |

用 `.withDuration(ms)`、`.delayed(ms)` 调整。逐帧动画（`animate*AsState`）用 `AppMotion.FAST / NORMAL / SLOW` 与 `AppMotion.enter / exit`。

## 性能：两种实现怎么选

| | 系统执行（`rememberNativeMotion` / `NativeLoop`） | 逐帧（`animate*AsState` / `Animatable`） |
|---|---|---|
| 适合 | 两个状态之间切换、循环 | 跟手、改颜色 / 尺寸 / Canvas |
| 能改 | 透明度、位移、缩放、旋转 | 任意 |
| 滑动、加载时 | 不掉帧 | 可能一顿一顿 |

写 `rememberNativeMotion` 时必须先把状态取成普通值：

```kotlin
var expanded by remember { mutableStateOf(false) }
val open = expanded                       // 不要省：lambda 里直接读 expanded，会偶发没有过渡
Box(rememberNativeMotion(open).graphicsLayer { rotationZ = if (open) 180f else 0f })
```

`rememberNativeMotion` / `NativeLoop` 不要加在懒加载列表项的最外层，外面再包一层 `Box`：长列表滚动会改列表项的坐标，动画结束时可能停在屏幕外，看起来是一块空白。`Reveal` 已经包好。

新出现的节点要先画一帧起点再切到终点，否则没有过渡 —— `Reveal` 已经处理，优先用它。
循环动画在后台、所在 Tab 未选中时由 `NativeLoop` 自动停。

## 验收

```bash
scripts/preview.sh 'component_demo?id=motion_unlock down:196,445 wait:450 shot:half wait:600 up wait:900 shot:sending'
```

截中途帧确认真的有过渡（只看首尾帧看不出问题），再在设置里打开「减弱动效」看一遍。
