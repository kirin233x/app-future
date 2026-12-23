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

## 车控 App 组件（`demo/WidgetsDemoPage.kt` 有全部用法）
### 图标与图片
| 组件 | 签名 | 说明 |
|---|---|---|
| `AppIcons` / `AppIcon(icon, modifier, size, tint)` | | 文字字形图标（通用 / 控车 / Tab）；接入设计稿后可整体替换为图片，调用方不变 |
| `AppImage` | `(url, modifier, contentScale = Crop, shape, placeholder, contentDescription)` | 网络 / 本地图片（`localImageUrl(path)`），加载中显示占位色。原生加载：Android Glide（`KRImageAdapter.kt`）、iOS SDWebImage（`KRImageHandler.m`）、鸿蒙 Kuikly 内置 |
| `Avatar` | `(url, name, size)` | 无图时显示名字首字 |
| `ImageGrid` | `(urls, maxCount = 9, spacing, onClick)` | 帖子九宫格：1 张大图，4 张 2×2，其他 3 列 |
| `ImagePreview` / `overlay.previewImages(urls, index)` | | 全屏左右滑动预览 |

### 首页 / 商城
| 组件 | 签名 | 说明 |
|---|---|---|
| `Banner` | `(items: List<BannerItem>, aspectRatio = 2.4f, autoPlayMs = 4000, onClick)` | 无限轮播，拖动时暂停 |
| `PageIndicator` | `(count, current)` | 圆点指示器 |
| `EntryGrid` | `(items: List<EntryItem>, columns = 4, iconSize, rowSpacing, onClick)` | 宫格入口，支持角标（`badge`："" 小红点） |
| `SearchBar` | `(value, onValueChange, placeholder, onClick = null, trailing)` | `onClick` 不为空是假搜索框（点击跳搜索页） |
| `SectionHeader` | `(title, subtitle, moreText = "更多", onMore)` | 楼层标题 |
| `NoticeBar` | `(text, color, icon, onClick, onClose)` | 公告 / 车辆提醒 |
| `PriceText` | `(cents, originalCents, points, size, color)` | 价格（分），划线价、积分 |
| `Tag` / `Chip` / `ChipGroup` | `ChipGroup(options, selected: Set<Int>, onChange, multiSelect, disabled)` | 标签、规格选择、话题多选（自动换行） |
| `RatingBar` | `(rating, max = 5, size, onRate)` | 评分 |
| `BottomActionBar` | `(bottomInset) { }` | 底部操作栏，避让安全区 |

### Tab 与列表
| 组件 | 签名 | 说明 |
|---|---|---|
| `AppTabRow` | `(titles, selectedIndex, scrollable, onSelect)` | 顶部 Tab，带下划线 |
| `TabPager` | `(titles, modifier, scrollableTabs, state, onPageChanged) { page -> }` | Tab + 左右滑动（社区「推荐 / 关注 / 车友圈」） |
| `SegmentedControl` | `(options, selectedIndex, onSelect)` | 分段选择 |
| `PagingList` | `(paginator, key, contentPadding, verticalSpacing, emptyText, prefetch, header) { item -> }` | 下拉刷新 + 加载更多 + 空态 / 错误态，配合 `core.paging.Paginator` |
| `PagingStaggeredGrid` | `(paginator, columns = 2, key, contentPadding, spacing) { item -> }` | 瀑布流分页（无下拉刷新，Kuikly 限制） |
| `LoadMoreFooter` | `(state, onRetry)` | 加载中 / 失败重试 / 没有更多 |
| `StateView(state: LoadState, onRetry) { content }` | `LoadState.Loading / Empty(text) / Error(AppError) / Content` | 整页状态切换；也可单独用 `LoadingView / EmptyView / ErrorView` |

### 控车 / 设置
| 组件 | 签名 | 说明 |
|---|---|---|
| `ActionButton` | `(icon, label, active, loading, enabled, size, onClick)` | 圆形控车按钮，`loading` 时转圈并防重复点击 |
| `RingProgress` | `(progress, size, strokeWidth, color, trackColor, sweep = 360f) { 中间内容 }` | 电量 / 充电环，`sweep = 270f` 为仪表盘样式 |
| `ProgressBar` | `(progress, height, color, trackColor)` | 线性进度 |
| `AppSwitch` / `SwitchItem` | `(checked, onCheckedChange, enabled, loading)` | 开关；`loading` 用于等待服务端结果 |
| `Stepper` | `(value, onValueChange, min, max, step, format)` | 空调温度（step 0.5）、购买数量 |
| `AppSlider` | `(value, onValueChange, range, steps, onValueChangeFinished)` | 座椅加热档位、音量 |
| `CountdownButton` | `(seconds = 60, text) { suspend 发送 → Boolean }` | 验证码倒计时，返回 false 不开始倒计时 |
| `AppTextArea` | `(value, onValueChange, placeholder, maxLength = 500, minHeight)` | 多行输入 + 字数统计 |

### 浮层补充
| `OverlayController` 方法 | 说明 |
|---|---|
| `suspend actionSheet(actions: List<SheetAction>, title): Int?` | 底部操作菜单，返回下标，取消为 null；`SheetAction(title, destructive, enabled)` |
| `previewImages(urls, index)` | 图片预览 |

### Kuikly 限制（写组件时注意）
- 输入长度限制用 `Modifier.maxLength(n, LengthLimitType.CHARACTER)`，不要在 `onValueChange` 里截断（光标会乱）。`AppTextField` / `AppTextArea` 已处理。
- 下拉刷新只有 `LazyListScope.pullToRefreshItem`；没有 `verticalScroll`、`Icon`、`PullToRefreshBox`。

## 新增组件
放在 `shared-uikit/.../components/`，颜色从 `AppColors` 取，点击用 `throttleClick`，在本文档补一行。

## 数据加载 `Resource`
| 接口 | 说明 |
|---|---|
| `rememberResource(vararg keys) { suspend → AppResult<T> }` | 进页面加载单个对象，`keys` 变化重新加载 |
| `rememberResourceFlow(vararg keys) { Flow<AppResult<T>> }` | 配合 `cache.load` 的「先缓存后网络」 |
| `Resource.value / error / loadState / reload() / update(v)` | `loadState` 直接给 `StateView`；已有数据时刷新失败不清空 |

`PagingStaggeredGrid(header = { … })`：占满整行的头部（Banner、分类），列表加载中也显示。
`AppIcons.of(key)`：服务端下发的图标 key，未知 key 返回默认图标。
