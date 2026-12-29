# 主题（深浅色 / 主题包 / 字号）`core.theme` + `uikit.theme`

## 职责
深浅色（跟随系统 / 浅色 / 深色）、主题包、字号档位，持久化用户选择，切换时全 App 实时重组，并同步状态栏文字颜色。

## 对外接口

### ThemeManager（core，`graph.core.theme`）
| 成员 | 说明 |
|---|---|
| `mode: StateFlow<ThemeMode>` | `SYSTEM` / `LIGHT` / `DARK`（持久化在 `KvIds.SETTINGS`） |
| `isDark: StateFlow<Boolean>` | 最终是否深色 |
| `setMode(mode)` | 切换 |
| `skin: StateFlow<String>` / `setSkin(id)` | 主题包：`default` 极简黑白（默认）、`blue` 经典蓝、`night` 极夜蓝、`lava` 熔岩橙、`teal` 松石绿（色值在 uikit `AppSkins`） |
| `fontSize: StateFlow<FontSizeMode>` / `setFontSize(mode)` | 跟随系统 / 小 0.9 / 标准 1 / 大 1.15 / 特大 1.3 |
| `reduceMotion: StateFlow<Boolean>` / `setReduceMotion(on)` | 减弱动效：系统设置或 App 内开关任一打开；UI 用 `AppMotion.reduced` |
| `fontScale: StateFlow<Float>` | 最终倍率，限制在 0.85–1.3：系统字号能调到 2 倍以上，固定高度的控件放不下 |
| `onSystemDarkChanged(dark)` / `onSystemFontScaleChanged(scale)` | 系统变化时由 `CoreGraph` 的系统状态订阅调用，业务不用管 |

### 调色板（uikit）
| API | 说明 |
|---|---|
| `AppColors.pageBg / cardBg / subtleBg / divider / textPrimary / textBody / textSecondary / textOnBrand / brand / brandSoft / disabled / success / warning / danger / mask` | **@Composable 读取**，自动跟随当前主题 |
| `AppColors.isDark` / `AppColors.current: AppPalette` | |
| `LightPalette` / `DarkPalette` | 两套色值，改品牌色改这里 |
| `AppDimens`（圆角、间距、高度） | 与主题无关的规范 |
| `AppFonts`（字号） | **@Composable 读取**，已乘字号倍率；不要写死 `16.sp`，否则不随字号档位变化 |
| `AppSkins.all` / `AppSkins.of(id)` | 主题包列表，`preview` 是选择器里的色块 |
| `AppTheme { }` | 主题根，BasePage 已自动包裹 |

## 用法示例
```kotlin
Box(Modifier.background(AppColors.cardBg)) {
    Text("标题", style = TextStyle(color = AppColors.textPrimary, fontSize = AppFonts.title))
}

val mode by graph.core.theme.mode.collectAsState()
ThemeMode.entries.forEach { m -> AppButton(m.label, secondary = m != mode) { graph.core.theme.setMode(m) } }
```

## 默认外观：极简黑白
- 黑、白、灰为主，品牌色等于正文色（浅色下近黑，深色下近白）。**彩色只表达含义**：绿 = 正常 / 电量，橙 = 提醒，红 = 危险 / 价格；图表用 `ChartColors`。装饰不用彩色。
- 实底色块上的文字用 `AppColors.on(底色)`，不要写 `textOnBrand` 或白色：深色黑白外观的主按钮是白底黑字，而红色按钮仍是白字。
- 发光、彩色渐变只在彩色主题包出现，用 `AppColors.current.monochrome` 判断（底部 Tab 就是这样做的）。
- 图标放在中性圆底里（`EntryGrid`、`ActionButton` 已经画好），颜色只加在图标上；`ActionButton` 选中时整圆变实底、图标反白。

## 新增颜色
`AppPalette` 加字段 → `LightPalette` / `DarkPalette` 各填一个值 → `AppColors` 加 getter。页面里不要写死颜色值。

## 新增主题包
在 `AppSkins.kt` 加一个 `AppSkin`：品牌色与浅底色各给浅色 / 深色两个值，其余颜色沿用基础调色板，需要整体偏色时用 `adjust`。按钮上是白字，品牌色与白色对比度不低于 4.5:1。

## 原生实现
状态栏：`KRSystemModule.setStatusBarStyle`（Android `systemUiVisibility`、iOS `preferredStatusBarStyle`、鸿蒙 `setWindowSystemBarProperties`）。
系统深色 / 字号：初始值是启动配置与 pageData 的 `isDarkMode`、`fontScale`，之后的变化由 `KRSystemModule.observe` 推送，不用重启页面。
- Android：Kuikly 容器在 manifest 里声明 `configChanges="uiMode|locale|layoutDirection|fontScale|orientation|screenSize|…"`，否则系统会重建页面、丢掉状态。**新增 Kuikly 容器 Activity 时也要写。**
- iOS：深色靠窗口里的探针 View 收 trait 变化；字号取 `UIFontMetrics`。
- 鸿蒙：`KuiklyViewDelegate.fontSizeScaleFollowSystem()` 返回 false，避免渲染层和 `AppFonts` 各放大一次。

## 注意
动态卡片的样式在 `genui/render/Tokens.kt`，颜色和字号跟随主题。
