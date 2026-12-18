# 主题（深浅色）`core.theme` + `uikit.theme`

## 职责
跟随系统 / 浅色 / 深色三种模式，持久化用户选择，切换时全 App 实时重组，并同步状态栏文字颜色。

## 对外接口

### ThemeManager（core，`graph.core.theme`）
| 成员 | 说明 |
|---|---|
| `mode: StateFlow<ThemeMode>` | `SYSTEM` / `LIGHT` / `DARK`（持久化在 `KvIds.SETTINGS`） |
| `isDark: StateFlow<Boolean>` | 最终是否深色 |
| `setMode(mode)` | 切换 |
| `onSystemDarkChanged(dark)` | 系统深色变化时调用（初始值来自宿主 pageData 的 `isDarkMode`） |

### 调色板（uikit）
| API | 说明 |
|---|---|
| `AppColors.pageBg / cardBg / subtleBg / divider / textPrimary / textBody / textSecondary / textOnBrand / brand / brandSoft / disabled / success / warning / danger / mask` | **@Composable 读取**，自动跟随当前主题 |
| `AppColors.isDark` / `AppColors.current: AppPalette` | |
| `LightPalette` / `DarkPalette` | 两套色值，改品牌色改这里 |
| `AppDimens`（圆角、间距、高度）/ `AppFonts`（字号） | 与主题无关的规范 |
| `AppTheme { }` | 主题根，BasePage 已自动包裹 |

## 用法示例
```kotlin
Box(Modifier.background(AppColors.cardBg)) {
    Text("标题", style = TextStyle(color = AppColors.textPrimary, fontSize = AppFonts.title))
}

val mode by graph.core.theme.mode.collectAsState()
ThemeMode.entries.forEach { m -> AppButton(m.label, secondary = m != mode) { graph.core.theme.setMode(m) } }
```

## 新增颜色
`AppPalette` 加字段 → `LightPalette` / `DarkPalette` 各填一个值 → `AppColors` 加 getter。页面里不要写死颜色值。

## 原生实现
状态栏：`KRSystemModule.setStatusBarStyle`（Android `systemUiVisibility`、iOS `preferredStatusBarStyle`、鸿蒙 `setWindowSystemBarProperties`）。
系统深色模式：三端宿主写入 pageData 的 `isDarkMode`（`KuiklyRenderActivity` / `AppPageData.m` / `AppPageData.ets`）。

## 注意
GenUI 示例（`genui/render/Tokens.kt`）有自己的固定浅色规范，不跟随主题。
