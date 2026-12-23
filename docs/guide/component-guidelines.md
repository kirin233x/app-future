# 组件规范（写 uikit 组件前必读）

## 视觉
- 颜色只用 `AppColors`，尺寸只用 `AppDimens`，字号只用 `AppFonts`，动效只用 `AppMotion`。确实缺的先补到 `theme/AppTheme.kt`，不在组件里写魔法数字。
- 图标只用 `AppIcon(AppIcons.X)`，不用字符或 emoji。尺寸用 `iconS / iconM / iconL / iconXL`。缺图标：改 `tools/icons/icons.json` 后 `cd tools/icons && npm i && npm run gen`。
- 同一行的图标与文字垂直居中；同类元素左边缘对齐；间距是 4 的倍数。
- 可点击区域 ≥ `AppDimens.touchTarget`（视觉可以更小，点击区要够）。
- 浅色、深色都要好看，两套都截图确认。

## 动效
- 出现和消失都要有动画。消失动画的前提是组件留在组合里：用 `visible: Boolean` 控制，不要 `if (show) Sheet()`；数据置空时保留最后一次内容直到退场结束。
- 弹窗、气泡 `NORMAL`；底部面板、抽屉 `SLOW`；按压、颜色 `FAST`。进场 `AppMotion.enter`，退场 `AppMotion.exit`。

## API
- 组件名 `AppXxx`（或无歧义的专有名）；参数顺序：数据 → 回调 → `modifier` → 可选配置 → 内容插槽。
- 受控：状态由外部传入，用 `onXxxChange` 通知；不在组件里偷存一份。
- 必须考虑：禁用、加载中、空、错误、超长文字、0 / 1 / 很多项、连续快速点击。
- 点击用 `Modifier.throttleClick`（步进器、滑块等需要连点的除外）。
- 每个对外函数写 KDoc：干什么、什么时候用、一段最短示例。
- uikit 不能引用 domain；不能用 `Dispatchers.*`、`java.*`、`String.format`。

## Kuikly 的坑（已踩过）
- Compose import 是 `com.tencent.kuikly.compose.*`，只有 `androidx.compose.runtime.*` 是官方包。
- 没有 `Popup`；浮层统一走 `OverlayPortal` / `LocalOverlay`（页面内图层），不要用 Kuikly 的 `Dialog` / `ModalBottomSheet`（独立窗口，会盖住 toast、没有退场动画）。
- `HorizontalPager` 不能用 `Int.MAX_VALUE` 虚拟页（页码 × 页宽会溢出 Int）。
- 输入长度限制用 `Modifier.maxLength`，不要在 `onValueChange` 里截断。
- 参考源码与官方示例：见 `.claude/skills/kuikly-compose-ui-framework`。

## 完成标准
1. 在 `shared-ui-kuikly/.../toolbox/catalog/XxxDemos.kt` 有演示：基础用法、各状态、各变体，附 `code` 示例。
2. `scripts/preview.sh 'component_demo?id=xxx'` 浅色、深色都看过图；有动画的截过中途帧；能交互的点过。
3. 运行 `python3 tools/docs/gen_components.py` 更新 `docs/modules/components.md`。
4. 能过 `:androidApp:assembleDebug` 和鸿蒙 `compileKotlinOhosArm64`；纯逻辑有单测。
