# 组件规范（写 uikit 组件前必读）

## 视觉
- 颜色只用 `AppColors`，尺寸只用 `AppDimens`，字号只用 `AppFonts`，动效只用 `AppMotion`。确实缺的先补到 `theme/AppTheme.kt`，不在组件里写魔法数字。
- 用户可以把字号调到特大：固定高度、`maxLines = 1`、等分宽度的地方，用 `FONT=xlarge scripts/preview.sh ..` 看一遍，日期、金额、操作提示不能被截断。
- 图标只用 `AppIcon(AppIcons.X)`，不用字符或 emoji。尺寸用 `iconS / iconM / iconL / iconXL`。全 App 一种画风：线宽 1.5（24 网格，`tools/icons/gen.mjs` 的 `STROKE`）、圆头圆角、单色。缺图标：改 `tools/icons/icons.json` 后 `cd tools/icons && npm i && npm run gen`。
- 同一行的图标与文字垂直居中；同类元素左边缘对齐；间距是 4 的倍数。
- 可点击区域 ≥ `AppDimens.touchTarget`（视觉可以更小，点击区要够）。
- 只有图标的按钮、只靠颜色区分的状态要写 `Modifier.a11y(..)`，见 [accessibility.md](accessibility.md)。
- 浅色、深色都要好看，两套都截图确认。

## 加载中、无数据、无网络、加载失败
全 App 只有一种样子，页面里不自己画：

| 场景 | 用什么 |
|---|---|
| 整页是一个对象 | `StateView(resource.loadState, onRetry = resource::reload) { … }` |
| 列表 | `PagingList` / `PagingStaggeredGrid` / `PagingGrid`，已内置；空文案写 `emptyText`，引导按钮写 `emptyAction` |
| 有数据但是空的 | `EmptyView("还没有订单", icon = …) { 引导按钮 }` |
| 页面里的一小块失败，其余照常 | `RetryRow { reload() }` |
| 已经有内容，刷新失败 | 保留内容，`overlay.showError(error)`；分页列表已内置 |
| 页面结构固定、第一次要等很久 | `StateView(.., loading = { DashboardSkeleton() })` 骨架屏，仅车况页在用 |
| 点按钮后等结果 | 按钮的 `loading`，或 `overlay.withLoading` |

- 四种状态共用一个版式（`StatePlaceholder`）：图案在内容区同一高度，切换时不跳；列表里或下方还有内容时按内容高度。
- 加载 250 ms 内完成就不显示转圈。
- 该显示哪种由错误类型决定（`AppError.exceptionType()`）：断网、没有权限、登录失效（「去登录」）、其他失败。页面不自己判断，也不要把 `error.userMessage` 单独画出来。
- 改样子只改 `ExceptionView.kt`；文案在 `ui_loading`、`ui_empty`、`ui_no_network`、`ui_load_failed`。

## 动效
- 出现和消失都要有动画。消失动画的前提是组件留在组合里：用 `visible: Boolean` 控制，不要 `if (show) Sheet()`；数据置空时保留最后一次内容直到退场结束。
- 选哪种动画、现成组件、时长曲线见 [motion.md](motion.md)；能用现成的就不自己写。
- 弹窗、气泡 `NORMAL`；底部面板、抽屉 `SLOW`；按压、颜色 `FAST`。进场 `AppMotion.enter`，退场 `AppMotion.exit`。

### 性能（动画会和列表滑动同时发生时必须遵守）
共享层的每次属性变化都要传给原生执行，而滑动时共享层正忙着创建卡片，逐帧计算的动画会一顿一顿。
- 只在两个状态之间切换的动画（收起、选中、淡入）用 `rememberNativeMotion(状态).graphicsLayer { 终值 }`，由系统插值；跟手的才逐帧算。
- 传给 `graphicsLayer` 的状态先取成局部 `val`，不要在 lambda 里直接读 `by` 委托的状态，否则偶发没有过渡、直接跳到终态。
- 动画只改位移 / 缩放 / 透明度，不改宽高、间距、字号；文字颜色直接切换（改颜色会重新测量文字）。
- `graphicsLayer` 动画不要直接加在 `Canvas` / `AppIcon` 上，外面套一层 `Box`：同一个节点上图层一变，全部绘制指令会重发。
- 占位图不要逐个做循环动画，整组用一个 `Skeleton`。
- 毛玻璃只用在固定的一两处（底栏、返回顶部），并传 `backdrop`；不要放进列表项。
- 改完用预览的 `perf` 动作量一下，见 [page-preview.md](page-preview.md)。

## API
- 组件名 `AppXxx`（或无歧义的专有名）；参数顺序：数据 → 回调 → `modifier` → 可选配置 → 内容插槽。
- 受控：状态由外部传入，用 `onXxxChange` 通知；不在组件里偷存一份。
- 必须考虑：禁用、加载中、空、错误、超长文字、0 / 1 / 很多项、连续快速点击。
- 点击用 `Modifier.throttleClick`（步进器、滑块等需要连点的除外）。
- 每个对外函数写 KDoc：干什么、什么时候用、一段最短示例。
- uikit 不能引用 domain；不能用 `Dispatchers.*`、`java.*`、`String.format`。

## Kuikly 的坑（已踩过）
- Compose import 是 `com.tencent.kuikly.compose.*`，只有 `androidx.compose.runtime.*` 是官方包。
- 文字用 `uikit.components.Text`，不用 `material3.Text`（检查会拦）：鸿蒙渲染层按可用宽度对齐，却按文字宽度给框，居中 / 右对齐的文字会整体偏右，越宽的屏偏得越多。升级 Kuikly 后在组件目录「字号」的「对齐」里复查。
- 没有 `Popup`；浮层统一走 `OverlayPortal` / `LocalOverlay`（页面内图层），不要用 Kuikly 的 `Dialog` / `ModalBottomSheet`（独立窗口，会盖住 toast、没有退场动画）。
- `HorizontalPager` 不能用 `Int.MAX_VALUE` 虚拟页（页码 × 页宽会溢出 Int）。
- 键盘不用页面处理：底座让整页变矮、把正在输入的输入框滚到键盘上方，弹窗和面板自己上移。页面里不要再按键盘高度加边距，会重复。底部按钮照常留 `bottomInset`。
- 直接用 `BasicTextField` 时必须挂 `Modifier.reportKeyboard()`（`AppTextField` 等已经带了），否则键盘会盖住它。用 `scripts/preview.sh` 的 `keyboard:300` 动作检查。
- 输入长度限制用 `Modifier.maxLength`，不要在 `onValueChange` 里截断。
- 参考源码与官方示例：见 `.claude/skills/kuikly-compose-ui-framework`。

## 完成标准
1. 在 `shared-ui-kuikly/.../toolbox/catalog/XxxDemos.kt` 有演示：基础用法、各状态、各变体，附 `code` 示例。
2. `scripts/preview.sh 'component_demo?id=xxx'` 浅色、深色都看过图；有动画的截过中途帧；能交互的点过。
3. 运行 `python3 tools/docs/gen_components.py` 更新 `docs/modules/components.md`。
4. 能过 `:androidApp:assembleDebug` 和鸿蒙 `compileKotlinOhosArm64`；纯逻辑有单测。
