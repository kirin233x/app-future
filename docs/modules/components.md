# 通用组件 `uikit.components`

所有组件颜色跟随深浅色主题，页面需继承 `BasePage` / `AppPage`（提供主题与浮层）。

## 基础
| 组件 | 签名 | 说明 |
|---|---|---|
| `AppTopBar` | `(title, topInset, showBack = true, right = null)` | 顶栏，自动避让状态栏，返回调 `Router.back()` |
| `AppCard` | `(title = null, modifier) { }` | 圆角卡片 |
| `AppButton` | `(text, modifier, enabled, loading, secondary, danger, onClick)` | 主 / 次 / 危险按钮，内置防连点 |
| `AppTextField` | `(value, onValueChange, placeholder, modifier, maxLength)` | 单行输入 |
| `ListItem` | `(title, value = "", showArrow = true, onClick = null)` | 列表项 |
| `InfoRow` | `(label, value, valueColor)` | 两列信息 |
| `AppDivider` | `(modifier)` | 分割线 |
| `Badge` | `(text, modifier)` | 角标，空串 = 小红点 |

## TabBar
| 组件 | 说明 |
|---|---|
| `TabItem(key, title, icon = "", badge = null, iconContent = null)` | `icon` 为文字图标；需要图片时传 `iconContent { selected -> }` |
| `AppTabBar(items, selectedKey, bottomInset) { item -> }` | 底部导航条（自动避让底部安全区） |
| `TabScaffold(items, bottomInset, initialKey, onTabChanged) { key -> }` | 内容区 + TabBar；Tab 首次选中才创建，切走保留状态 |

```kotlin
TabScaffold(listOf(TabItem("home", "首页", "⌂"), TabItem("mine", "我的", "☺", badge = "")), bottomInset) { key ->
    when (key) { "home" -> HomeTab(); else -> MineTab() }
}
```

## 选择器
| 组件 | 说明 |
|---|---|
| `WheelPicker(items, selectedIndex, onSelected, modifier, visibleCount = 5, itemHeight = 40.dp)` | 滚轮，停止后自动吸附 |
| `PickerSheet(visible, title, onDismiss, onConfirm, bottomInset) { }` | 底部弹层外壳（取消 / 标题 / 确定） |
| `DatePickerSheet(visible, initial: LocalDate, onDismiss, title, min, max, bottomInset) { date -> }` | 年月日，自动处理大小月 / 闰年 / 上下限 |
| `CityPickerSheet(visible, onDismiss, title, initial: List<String>, levels = 2, source = BuiltinRegions, bottomInset) { path: List<Region> -> }` | 省市（区）联动 |

```kotlin
var show by remember { mutableStateOf(false) }
ListItem("生日", date.toString(), onClick = { show = true })
DatePickerSheet(show, initial = date, onDismiss = { show = false }) { date = it; show = false }

CityPickerSheet(showCity, onDismiss = { showCity = false }, initial = listOf("广东省", "深圳市")) { path ->
    city = path.joinToString(" ") { it.name }; showCity = false
}
```

城市数据：`core.region` 的 `BuiltinRegions`（34 个省级行政区 + 地级市，北京 / 上海 / 深圳带区县示例）。
需要完整三级 / 标准 adcode：实现 `fun interface RegionDataSource { suspend fun provinces(): List<Region> }`（接口拉取或读 assets）传给 `source`。

## 浮层：Toast / 确认框 / Loading
```kotlin
val overlay = LocalOverlay.current
overlay.toast("已保存")
scope.launch {
    if (overlay.confirm("确认退出登录？", destructive = true, confirmText = "退出")) logout()
    overlay.withLoading("提交中") { repo.submit() }
}
```
| `OverlayController` 方法 | 说明 |
|---|---|
| `toast(text)` | 2 秒自动消失 |
| `showLoading(text) / hideLoading() / isLoading` | 全屏遮罩，拦截点击 |
| `suspend withLoading(text) { }` | 自动显示 / 隐藏 |
| `suspend confirm(title, message, confirmText, cancelText, destructive): Boolean` | 挂起直到用户选择；`cancelText = null` 为单按钮提示框 |
| `showConfirm(ConfirmSpec)` | 回调式 |

`ConfirmDialog(spec, onResult)` 也可单独使用。

## 新增组件
放在 `shared-uikit/.../components/`，颜色从 `AppColors` 取，点击用 `throttleClick`，在本文档补一行。
