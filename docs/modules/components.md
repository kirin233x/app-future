# 通用组件 `uikit.components`

全部组件都能在 App 里看到实际效果：我的 → 开发工具箱（在最下面），可按中英文名搜索，每个组件页底部有可复制的示例代码。
不装 App 也能看：`scripts/preview.sh 'component_demo?id=<id>'`，见 [page-preview.md](../guide/page-preview.md)。
完整参数看源码 KDoc；写新组件先读 [component-guidelines.md](../guide/component-guidelines.md)。

> 下面「组件一览」由 `python3 tools/docs/gen_components.py` 从工具箱目录生成，不要手改；改演示后重新运行。

<!-- catalog:start -->
## 设计基础
| 组件 | 说明 | 演示 id |
|---|---|---|
| **图标** `Icon` | 统一 24 网格的矢量图标：圆角粗线 + 实心选中态（自绘的车控图标只有线性） | `icons` |
| **颜色** `Color` | 语义色，深浅色自动切换 | `colors` |
| **字号** `Typography` | 五档字号 | `typography` |

<details><summary>示例代码</summary>

```kotlin
// 图标
AppIcon(AppIcons.LOCK, size = AppDimens.iconL, tint = AppColors.brand, filled = selected)

// 颜色
Modifier.background(AppColors.cardBg)

// 字号
TextStyle(fontSize = AppFonts.body)
```
</details>

## 导航
| 组件 | 说明 | 演示 id |
|---|---|---|
| **底部标签栏** `TabBar` | 玻璃胶囊，内容从下面透过去；彩色主题包带流动光晕；上滑浏览自动收起 | `tabbar` |
| **顶部导航栏** `TopBar` | 标题居中不压按钮，支持副标题、多操作、滚动渐显与编辑态 | `topbar` |
| **标签页** `Tabs` | 下划线 / 胶囊两种样式，指示器跟随翻页进度 | `tabs` |
| **侧边栏与锚点** `SideBar` | 左侧分类或吸顶 Tab，与内容双向联动 | `sidebar` |
| **抽屉** `Drawer` | 左 / 右侧滑面板，遮罩渐变，可拖动关闭 | `drawer` |
| **步骤条** `Steps` | 横向 / 纵向 / 出错态，以及带上一步、下一步的步骤导航器 | `steps` |
| **分页** `Pagination` | 页码与圆点指示器 | `pagination` |
| **字母索引** `IndexBar` | 按住滑动跟手选择，弹出字母气泡 | `indexbar` |
| **树形视图** `TreeView` | 多级展开，箭头旋转、高度过渡 | `tree` |
| **子标题** `SubHeader` | 列表分组的小标题，可带操作或折叠箭头 | `subheader` |
| **宫格** `EntryGrid` | 图标入口（中性圆底），支持角标、彩色图标与分页 | `grid` |
| **返回顶部** `BackTop` | 滚动一段后弹出 | `backtop` |

<details><summary>示例代码</summary>

```kotlin
// 底部标签栏
TabScaffold(tabs, bottomInset) { key ->
    val list = rememberLazyListState()
    TabBarScrollEffect(list)   // 随滚动收起
    LazyColumn(state = list, contentPadding = PaddingValues(
        bottom = TabBarDefaults.contentBottom(TabBarStyle.FLOATING, bottomInset).dp)) { … }
}
// 右侧单独的圆钮：TabScaffold(tabs, bottomInset, action = TabAction(AppIcons.SPARKLE, "助手") { … })

// 顶部导航栏
AppTopBar("订单", topInset, actions = listOf(
    TopBarAction("搜索", AppIcons.SEARCH) { … }))

// 标签页
TabPager(listOf("推荐", "关注"), badges = mapOf(1 to "")) { page -> … }

// 侧边栏与锚点
LinkedSections(listOf(LinkedSection("座椅", seats), …), nav = SectionNav.SIDE) { Row(it) }

// 抽屉
Box {
    Page()
    AppDrawer(open, { open = false }, DrawerSide.RIGHT) { … }
}

// 步骤条
Steps(listOf(StepItem("提交"), StepItem("审核")), current = 1)
StepNavigator(items, step, { step = it }, onFinish = { … }) { … }

// 分页
Pagination(page, totalPages = 20) { page = it }
PageDots(count) { pager.currentPage + pager.currentPageOffsetFraction }

// 字母索引
IndexBar(letters, current) { scope.launch { list.scrollToItem(indexOf(it)) } }

// 树形视图
TreeView(nodes, expanded, { expanded = it }, selected) { selected = it.key }

// 子标题
SubHeader("最近使用", action = "清空") { clear() }

// 宫格
PagedEntryGrid(entries, rows = 2) { openLink(it.key) }

// 返回顶部
BackTop(list, Modifier.align(Alignment.BottomEnd).padding(16.dp))
```
</details>

## 输入与控件
| 组件 | 说明 | 演示 id |
|---|---|---|
| **按钮** `AppButton` | 五种层级、三档尺寸；一屏最多一个主按钮 | `button` |
| **图标按钮** `IconButton / Fab` | 仅图标按钮、悬浮按钮、按钮组 | `icon_button` |
| **输入框** `AppTextField` | 单行、多行、金额 | `text_field` |
| **验证码** `CodeInput` | 分格验证码、支付密码、获取验证码倒计时 | `code_input` |
| **搜索框** `SearchBar` | 可输入、假搜索框、取消按钮 | `search` |
| **开关** `AppSwitch` | 开关、设置项、状态按钮 | `switch` |
| **单选 / 多选** `Radio / Checkbox` | 全选与半选、描述、上限 | `checkbox` |
| **标签选择** `Chip / Segment` | 胶囊标签、分段选择器 | `chips` |
| **下拉筛选** `FilterBar` | 多个条件的下拉筛选，包住下面的列表 | `filter` |
| **滑块** `AppSlider` | 连续、档位、区间 | `slider` |
| **步进器 / 评分** `Stepper / Rating` | 长按连续加减；半星与滑动打分 | `stepper` |
| **选择器** `Picker` | 日期、时间、单列、多列、联动、城市 | `picker` |
| **日历** `Calendar` | 内嵌月历、日期区间 | `calendar` |
| **上传** `Uploader` | 进度、排队、暂停、失败重试、删除、上限 | `uploader` |
| **表单** `AppForm` | 预约试驾：校验、联动、异步校验、定位错误 | `form` |

<details><summary>示例代码</summary>

```kotlin
// 按钮
AppButton("提交", Modifier.fillMaxWidth(), loading = submitting) { submit() }
AppButton("取消", variant = ButtonVariant.Secondary, size = ButtonSize.Medium) { }

// 图标按钮
AppIconButton(AppIcons.SHARE, "分享") { share() }
AppFab(AppIcons.ADD, "发帖", text = "发帖", expanded = !scrolling) { }

// 输入框
AppTextField(phone, { phone = InputFilters.digits(it) }, "请输入手机号",
    label = "手机号", keyboardType = KeyboardType.Phone, maxLength = 11, error = error)

// 验证码
CodeInput(code, { code = it; wrong = false }, error = wrong) { verify(it) }

// 搜索框
SearchBar(q, { q = it }, onSearch = { search(it) }, onCancel = { q = "" })

// 开关
SwitchItem("高温保护", on, { on = it }, loading = saving)

// 单选 / 多选
CheckboxGroup(options, selected, { selected = it }, selectAllText = "全选")
RadioGroup(options, index, { index = it }, horizontal = true)

// 标签选择
ChipGroup(options, selected, { selected = it }, multiSelect = true)
SegmentedControl(options, index, Modifier.fillMaxWidth()) { index = it }

// 下拉筛选
FilterBar(menus, filters, { filters = it }, Modifier.weight(1f)) { PagingList(...) }

// 滑块
AppSlider(volume, { volume = it }, range = 0f..100f, valueLabel = { "${it.roundToInt()}%" })
RangeSlider(price, { price = it }, range = 0f..50f)

// 步进器 / 评分
Stepper(count, { count = it }, min = 1.0, max = 99.0)
RatingBar(score, onRate = { score = it }, allowHalf = true)

// 选择器
DatePickerSheet(show, date, onDismiss = { show = false }) { date = it; show = false }

// 日历
DateRangePickerSheet(show, onDismiss = { show = false }, min = today, max = in90Days) { from, to -> }

// 上传
val photos = rememberUploaderState(maxCount = 6) { path, progress -> upload(path, progress) }
Uploader(photos) { pickImages() }

// 表单
class MyForm : AppFormState() {
    val name = field("", Rules.required("请输入姓名"), Rules.length(2, 20))
}
val form = remember { MyForm() }
AppForm { FormTextItem("姓名", form.name, "请输入") }
if (form.validate()) submit()
```
</details>

## 展示
| 组件 | 说明 | 演示 id |
|---|---|---|
| **列表项** `ListItem / CellGroup` | 分组卡片自动加分割线，图标、角标、箭头始终对齐 | `cell` |
| **徽标** `Badge` | 红点、数字、文字，可挂在任意内容右上角 | `badge` |
| **标签** `Tag` | 浅底 / 实心 / 描边，三档大小，可带图标、可关闭 | `tag` |
| **头像** `Avatar` | 图片、首字、图标占位，在线状态，头像组 | `avatar` |
| **分割线** `Divider` | 横向 / 竖向、缩进、虚线、带文字 | `divider` |
| **统计数值** `Statistic` | 大数字 + 单位 + 趋势，数值变化时滚动 | `statistic` |
| **进度条** `Progress` | 线形、环形、仪表盘、分段、占比 | `progress` |
| **加载动效** `LoadingIndicator` | 圆环、跳点、音浪三种 | `loading_indicator` |
| **倒计时与时钟** `Countdown / TextClock` | 倒计时、秒表、实时时钟，切后台不会走慢 | `countdown` |
| **价格** `PriceText` | 大小字基线对齐，可带积分和划线价 | `price` |
| **公告栏** `NoticeBar` | 放不下自动滚动，多条上下轮播 | `notice_bar` |
| **时间线** `Timeline` | 物流、维修进度，连线高度跟随内容 | `timeline` |
| **描述列表** `Descriptions` | 订单信息、参数表，可多列、可复制 | `descriptions` |
| **数据表** `DataTable` | 对比几个数、列参数，列宽跟着内容，放不下横向滑动 | `data_table` |
| **富文本** `RichText` | 颜色、链接、图标混排，长文展开收起，跑马灯 | `rich_text` |
| **Markdown** `MarkdownText` | 标题、列表、表格、代码、链接、图片，长按选字复制，可以边生成边显示 | `markdown` |

<details><summary>示例代码</summary>

```kotlin
// 列表项
CellGroup("通用") {
    ListItem("清除缓存", "128MB", onClick = { })
    ListItem("关于", icon = AppIcons.INFO, onClick = { })
}

// 徽标
BadgedBox(Formats.badge(unread)) {
    AppIcon(AppIcons.BELL, size = AppDimens.iconL)
}

// 标签
Tag("新品", color = AppColors.danger, style = TagStyle.SOLID)

// 头像
Avatar(user.avatar, user.name, AvatarSize.L, status = AvatarStatus.ONLINE)
AvatarGroup(members, total = 128)

// 分割线
AppDivider(indent = 16.dp)
AppDivider(text = "或")
AppDivider(dashed = true)

// 统计数值
Statistic("本月里程", 1286.0, unit = "km", trend = Trend("12%", up = true))

// 进度条
ProgressBar(0.72f, label = "72%")
RingProgress(0.72f, sweep = 270f) { Text("72%") }
GaugeProgress(86f, max = 160f) { … }

// 加载动效
LoadingSpinner()
LoadingDots()
LoadingBars()

// 倒计时与时钟
CountdownText(order.expireAt, pattern = "剩余 mm:ss") { reload() }
CountdownBlocks(activity.endAt)
TextClock(pattern = "HH:mm:ss")

// 价格
PriceText(129_900, originalCents = 159_900)

// 公告栏
NoticeBar("车辆今晚 02:00 进行升级", onClose = { })
NoticeCarousel(notices) { index -> open(index) }

// 时间线
Timeline(listOf(TimelineItem("已到店", "10:20", state = TimelineState.CURRENT)))

// 描述列表
Descriptions(listOf(DescriptionItem("订单号", no, onCopy = { })))

// 数据表
DataTable(listOf("", "这周", "上周"), listOf(listOf("里程", "128 km", "140 km")))

// 富文本
RichText {
    text("我已阅读并同意")
    link("《用户协议》") { }
}
ExpandableText(content, collapsedLines = 3)

// Markdown
MarkdownText("本周开了 **128 公里**")
MarkdownText(answer, streaming = true)
```
</details>

## 反馈与浮层
| 组件 | 说明 | 演示 id |
|---|---|---|
| **轻提示** `Toast` | 屏幕居中显示，不挡操作；弹窗、底部面板打开时也在最上层。 | `toast` |
| **加载** `Loading` | 遮罩加载卡片：200 毫秒内结束不出现，避免一闪而过；可用成功 / 失败收尾。 | `loading` |
| **底部提示条** `Snackbar` | 带一个操作的提示，到时自动消失，不挡页面。 | `snackbar` |
| **通知横幅** `Notice` | 从顶部滑入的应用内通知，可点击、上滑收起。 | `notice` |
| **大图预览** `ImagePreview` | 淡入放大进入，左右滑动，点击或返回键关闭。 | `image_preview` |
| **弹窗** `AppDialog` | 确认、输入、图文与自定义内容。宽度固定，进出场都有动画。 | `dialog` |
| **底部面板** `AppBottomSheet` | 半模态面板：滑入滑出，下拉、点遮罩、返回键都能关闭，自动避让安全区与键盘。 | `bottom_sheet` |
| **操作菜单** `ActionSheet` | 从底部弹出的一组操作，支持图标、描述、选中与危险项。 | `action_sheet` |
| **气泡提示** `AppPopover / AppTooltip` | 锚定在组件旁、带箭头，自动选择上下方向，不会超出屏幕。 | `popover` |
| **下拉菜单** `AppMenu` | 锚定在按钮旁的菜单，左右边缘自动对齐按钮，支持图标、选中、分组与危险项。 | `menu` |
| **全屏模态** `ContentCover` | 盖住整个页面的临时流程，从底部升起或淡入，返回键关闭。 | `content_cover` |
| **骨架屏** `Skeleton` | 首次加载时的占位，浅色扫光、深色呼吸。优先用预置，也能自由组合。 | `skeleton` |
| **加载、空、错误** `StateView` | 全 App 统一的四种状态：加载中、无数据、无网络、加载失败。同一个版式，切换时图案和文字不跳。 | `exception` |

<details><summary>示例代码</summary>

```kotlin
// 轻提示
val overlay = LocalOverlay.current
overlay.toast("已复制")
overlay.toastSuccess("已保存")
overlay.showError(error)       // 失败用它：用户取消不提示，同一句不重复

// 加载
overlay.withLoading("提交中") { repo.submit() }

overlay.showLoading("正在解锁")
overlay.finishLoading("已解锁")            // 变成对勾后自动消失
overlay.finishLoading("解锁失败", success = false)

// 底部提示条
if (overlay.snackbar("已移到回收站", "撤销")) restore()   // 挂起
overlay.showSnackbar("已下载", "查看") { open() }

// 通知横幅
overlay.showNotice("充电完成", "已充至 90%", AppIcons.CHARGE) { openCharging() }

// 弹窗
if (overlay.confirm("退出登录？", "退出后将收不到车辆通知")) logout()
val name = overlay.prompt("修改昵称", initial = "小艾") ?: return

AppDialog(show, onDismiss = { show = false }, title = "发现新版本", actions = listOf(
    DialogAction("以后再说") { show = false },
    DialogAction("立即更新", DialogActionStyle.PRIMARY) { update() },
))

// 底部面板
AppBottomSheet(show, onDismiss = { show = false }, title = "筛选",
    leading = { SheetTextButton("重置") { reset() } },
    trailing = { SheetTextButton("确定", primary = true) { apply() } },
) { … }

// 操作菜单
when (overlay.actionSheet(listOf(SheetAction("拍照"), SheetAction("从相册选择")))) {
    0 -> takePhoto()
    1 -> pickImage()
}

// 气泡提示
val anchor = rememberOverlayAnchor()
AppIcon(AppIcons.QUESTION, Modifier.overlayAnchor(anchor).throttleClick { show = true })
AppTooltip(show, anchor, "按 CLTC 工况估算", onDismiss = { show = false })

// 下拉菜单
val anchor = rememberOverlayAnchor()
AppIcon(AppIcons.MORE, Modifier.overlayAnchor(anchor).throttleClick { show = true })
AppMenu(show, anchor, listOf(MenuItem("编辑", AppIcons.EDIT), MenuItem("删除", AppIcons.DELETE, destructive = true)),
    onDismiss = { show = false }) { index -> … }

// 全屏模态
ContentCover(show, onDismiss = { show = false }) {
    Column { AppTopBar("编辑", topInset, showBack = false) { SheetTextButton("关闭") { show = false } } }
}

// 骨架屏
StateView(state, onRetry = ::reload, loading = { SkeletonList(count = 5) }) { … }

Skeleton { Column { SkeletonAvatar(); SkeletonText(lines = 3) } }

// 加载、空、错误
StateView(resource.loadState, onRetry = resource::reload) { … }      // 整页
PagingList(paginator, emptyText = "还没有订单") { … }                   // 列表，已内置
RetryRow { reload() }                                                 // 页面里的一小块
```
</details>

## 容器与列表
| 组件 | 说明 | 演示 id |
|---|---|---|
| **卡片** `Card` | 标题、副标题、右侧操作，描边 / 投影 / 渐变 | `card` |
| **轮播** `Swiper / Banner` | 自动播放、首尾循环、露出两侧、缩放；布局切换后可接着看原来那页 | `swiper` |
| **横划卡** `HorizontalCards` | 横向滑动，松手吸附到卡片起点 | `horizontal_cards` |
| **折叠面板** `Collapse / Accordion` | 高度动画、箭头旋转，手风琴同时只开一个 | `collapse` |
| **滑动操作** `SwipeAction` | 左滑露出删除、置顶，打开一个收起另一个 | `swipe_action` |
| **分组列表** `GroupedList` | 组标题吸顶，被下一组顶走 | `grouped_list` |
| **下拉刷新** `RefreshList` | 不分页的页面用：进页面用已有的数据，下拉才重新请求 | `refresh_list` |
| **刷新与加载** `PagingList` | 下拉刷新、滑到底加载更多、失败重试、没有更多 | `paging_list` |
| **瀑布流** `WaterFlow` | 不等高内容双列排布，自动填最短的一列 | `water_flow` |
| **拖拽排序** `ReorderableColumn` | 按住右侧手柄拖动，其他项实时让位 | `reorder` |
| **栅格与分栏** `GridRow / SplitLayout` | 按宽度断点决定列数，兼顾折叠屏和平板 | `grid_row` |
| **折叠屏与大屏** `LocalWindowInfo / TabletopLayout` | 侧边导航、双栏、折痕避让；切换设备看布局怎么变 | `adaptive` |
| **流式布局** `FlowRow` | 放不下自动换行（Kuikly 自带，uikit 不再封装） | `flow_row` |

<details><summary>示例代码</summary>

```kotlin
// 卡片
AppCard("我的车辆", action = "管理", onAction = { }) { … }
AppCard(variant = CardVariant.ELEVATED) { … }

// 轮播
Banner(items, showTitle = true) { open(it.link) }
Swiper(count, Modifier.height(160.dp), peek = 24.dp, sideScale = 0.92f) { i -> … }

// 横划卡
HorizontalCards(items.size, itemWidth = 240.dp) { i -> CardView(items[i]) }

// 折叠面板
Collapse("配送说明", open, { open = it }) { … }
Accordion(titles, index, { index = it }) { i -> Text(answers[i]) }

// 滑动操作
val group = rememberSwipeActionGroup()
SwipeAction(id, group, listOf(SwipeActionItem("删除", AppColors.danger) { })) { ListItem(…) }

// 分组列表
GroupedList(groups, key = { it.id }) { ListItem(it.name) }

// 下拉刷新
val models = rememberKept(graph.carSale.models)
RefreshList(models.refreshing, models::reload) { items(models.value.orEmpty()) { … } }

// 刷新与加载
PagingList(paginator, key = { it.id }) { ItemView(it) }

// 瀑布流
WaterFlow { items.forEach { CardView(it) } }
PagingStaggeredGrid(paginator, key = { it.id }) { CardView(it) }

// 拖拽排序
ReorderableColumn(items, { it.id }, { a, b -> items = items.moved(a, b) }) { item, handle, _ -> … }

// 栅格与分栏
GridRow { Card(Modifier.span(compact = 12, medium = 6, expanded = 4)) }
AdaptiveGrid(minItemWidth = 150.dp) { … }
SplitLayout(showDetail, list = { }, detail = { })

// 折叠屏与大屏
val window = LocalWindowInfo.current
if (window.canSplit) TwoPane() else OnePane()
window.posture   // FLAT / TABLETOP / BOOK
LazyColumn(contentPadding = readablePadding()) { … }
TabletopLayout(top = { Video() }, bottom = { Controls() })

// 流式布局
FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { Tag(it) } }
```
</details>

## 媒体与图形
| 组件 | 说明 | 演示 id |
|---|---|---|
| **图片** `AppImage` | 网络 / 本地图片，自带加载占位、失败占位、淡入与重试；GIF 自动播放。 | `image` |
| **大图预览** `ImagePreview` | 左右滑动、双指缩放、双击放大、单击关闭。 | `image_preview` |
| **选照片** `MediaTile` | 选照片页的一格：序号、视频时长、选满后变暗；多格用 PagingGrid 按顺序排。业务页面用 pickMedia 打开整个选择页，数量在 MediaLimits 里限制。 | `media_tile` |
| **帧动画** `FrameAnimation` | 按固定帧率切换内容或图片，适合充电、扫描这类少量帧的动效。 | `frame_animation` |
| **视频** `AppVideo` | 封面、进度拖动、静音、全屏、失败重试；滑出屏幕自动暂停。 | `video` |
| **3D 模型** `Scene3D` | 单指转动、双指缩放；可换贴图、开合部件、换天空盒、在模型上放标签。必须处理 error，设备不支持时换成平面图。 | `scene3d` |
| **内嵌网页** `AppWebView` | 默认只打开 https；App 与网页双向通信；carai:// 链接走路由。 | `web_view` |
| **网页容器** `WebContainer` | 按域名和入口开放 JS 方法，权限统一登记，打开网页时不用传回调。 | `web_container` |
| **折线图** `LineChart` | 随时间变化的数据。点按或横向拖动查看每个点的数值。 | `line_chart` |
| **柱状图** `BarChart` | 各时段用量对比，支持并排、堆叠和负值。 | `bar_chart` |
| **环形图** `DonutChart` | 看各部分占比，右侧列出数值；点一项高亮，再点取消。 | `donut_chart` |
| **雷达图** `RadarChart` | 3–8 个维度的综合评价，最多 3 个系列。点维度查看数值。 | `radar_chart` |
| **二维码** `QrCode` | 本地生成，支持中文、中间放图标；深色模式保持白底保证能扫。 | `qr_code` |
| **条形码** `BarCode` | Code 128，用于券码、工单号。 | `bar_code` |
| **画布与图形** `Canvas` | 直线、矩形、圆、弧、多边形、曲线与渐变的画法。 | `canvas` |
| **签名板** `SignaturePad` | 手写签名，支持撤销、清除，导出 SVG。 | `signature` |
| **水印** `Watermark` | 平铺在内容上层，不影响点击。 | `watermark` |
| **分享面板** `overlay.share` | 只显示能用的渠道；带「生成海报」，海报可以保存或分享出去。 | `share` |
| **分享海报** `SharePoster` | 图片 + 标题 + 二维码；任何一块界面都能用 snapshotTarget 存成图片。 | `share_poster` |
| **开屏页** `SplashScreen` | 全屏图片加倒计时，随时可以跳过。首页已接好，内容由后台下发，见 promotion.md。 | `splash_screen` |
| **活动弹窗** `overlay.imagePopup` | 一张竖图加关闭按钮，和确认框排队弹出。 | `image_popup` |
| **新功能引导** `AppGuide` | 周围变暗，逐个介绍组件。每个账号只出现一次，组件不在屏幕里就跳过，见 guide.md。 | `guide` |

<details><summary>示例代码</summary>

```kotlin
// 图片
AppImage(url, Modifier.size(80.dp), shape = CircleShape)
AppImage(url, Modifier.fillMaxWidth().aspectRatio(2f), retryable = true)
AppImage(url, Modifier.size(80.dp), fallback = { DefaultPicture() })
AppImage(url, Modifier.size(200.dp, 80.dp), reveal = 0.5f) // 只显示左边一半，边缘渐隐

// 大图预览
val overlay = LocalOverlay.current
ImageGrid(urls) { index -> overlay.previewImages(urls, index) }

// 选照片
val picked = pickMedia(graph, overlay, MediaLimits(maxImages = 9, maxVideos = 1, maxTotal = 9, maxVideoSeconds = 60))
PagingGrid(paginator, columns = 3, key = { it.id }, spacing = 2.dp) { photo ->
    MediaTile(photo.uri, order = selected.indexOf(photo) + 1, onToggle = { toggle(photo) }) { preview(photo) }
}

// 帧动画
FrameAnimation(frameCount = 4, fps = 4) { frame -> BatteryFrame(frame) }
FrameAnimation(frames = urls, Modifier.size(120.dp), fps = 8)

// 视频
AppVideo(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    cover = coverUrl,
    onFullscreen = { Router.push(Pages.VIDEO, mapOf("url" to url)) })

// 3D 模型
val scene = rememberScene3DState()
Scene3D("scene3d/demo_car", SceneStyle("scene3d/env/studio"), Modifier.fillMaxSize(), scene,
    rotations = rotations, texture = texture, anchors = anchors) { node -> select(node) }
if (scene.error != null) CarSideArt()

// 内嵌网页
val web = rememberWebViewState()
AppWebView(url, Modifier.fillMaxSize(), web,
    onMessage = { json -> handle(json) })
web.evaluate("document.title") { title = it }
// 网页里：window.CarAI.postMessage(JSON.stringify({type: 'close'}))

// 网页容器
Router.openWeb(url, scene = WebScenes.ACTIVITY.id)
// 网页里：
const user = await carai.call('account.profile')
carai.on('theme', e => setDark(e.dark))
// App 里登记方法：
class OrderWebModule(..) : WebModule {
    override val methods = listOf(WebMethod("order.pay", WebScopes.APP, "支付") { c -> .. })
}

// 折线图
LineChart(
    labels = listOf("周一", "周二", "周三"),
    series = listOf(ChartSeries("能耗", listOf(15.2, 14.1, 16.8))),
    unit = " kWh",
)

// 柱状图
BarChart(
    labels = listOf("1月", "2月", "3月"),
    series = listOf(ChartSeries("里程", listOf(820.0, 640.0, 910.0))),
    unit = " km",
)

// 环形图
DonutChart(
    listOf(ChartSlice("行驶", 78.0), ChartSlice("空调", 14.0)),
    unit = " kWh", centerLabel = "总能耗",
)

// 雷达图
RadarChart(
    axes = listOf(RadarAxis("平稳"), RadarAxis("节能"), RadarAxis("安全")),
    series = listOf(ChartSeries("本周", listOf(82.0, 74.0, 91.0))),
)

// 二维码
QrCode("https://example.com/invite/1", size = 200.dp) {
    AppIcon(AppIcons.CAR, tint = AppColors.brand)
}

// 条形码
BarCode("CAR-2026-0001")

// 画布与图形
Canvas(Modifier.size(64.dp)) {
    drawCircle(color)
    drawPath(path, Brush.verticalGradient(colors))
}

// 签名板
val sign = rememberSignatureState()
SignaturePad(sign)
AppButton("提交", enabled = !sign.isEmpty) { upload(sign.toSvg()) }

// 水印
Watermark("张三 8000") { ContractContent() }

// 分享面板
scope.launch { overlay.share(ShareContent.Link(url, title, description, imageUrl)) }
scope.launch { overlay.share(ShareContent.Image(path)) }

// 分享海报
val snapshot = rememberSnapshotState()
SharePoster(link, Modifier.snapshotTarget(snapshot))
snapshot.capture(core).onSuccess { path -> overlay.share(ShareContent.Image(path)) }

// 开屏页
SplashScreen(localImageUrl(path), onFinish = { splash = null }, onOpen = { openLink(link) })

// 活动弹窗
if (overlay.imagePopup(imageUrl)) openLink(link)

// 新功能引导
AppGuide("car.header", ready = status != null, steps = listOf(GuideStep(anchor, "助手", "可以直接说话控车")))
```
</details>

## 动效
| 组件 | 说明 | 演示 id |
|---|---|---|
| **解锁车辆** `HoldButton + PulseRings` | 长按确认 → 下发中 → 车灯亮起，三段动画讲清楚当前到哪一步 | `motion_unlock` |
| **充电中** `WaveFill + RollingText` | 液面流动表示正在充，数字翻牌表示在变 | `motion_charge` |
| **曲线与时长** `MotionCurve` | 同一段位移，四条曲线的手感 | `motion_curve` |
| **依次入场** `Reveal` | 首屏内容错开 40 毫秒出现，滚动出来的不再播 | `motion_reveal` |
| **内容切换** `ContentSwitch` | 步骤、登录方式切换，按前进后退决定方向 | `motion_switch` |
| **翻牌数字** `RollingText` | 每一位单独滚动，适合不断变化的数字 | `motion_rolling` |
| **操作反馈** `BurstIcon / Shake / ResultMark` | 点赞迸发、出错抖动、成功对勾 | `motion_feedback` |
| **飞入购物车** `FlyLayer` | 商品沿抛物线落进购物车，落地后数字再加一 | `motion_fly` |
| **扩散光圈** `PulseRings / NativeLoop` | 搜索钥匙、寻车；系统执行的循环，不占用页面线程 | `motion_pulse` |
| **行驶中** `NativeLoop` | 近处快、远处慢，几层循环平移叠出速度感 | `motion_drive` |
| **空调送风** `NativeLoop + RollingText` | 风扇转速跟着风量变，制热时变成橙色 | `motion_air` |
| **车辆体检** `rememberNativeMotion + ContentSwitch` | 扫描线走到哪、清单就勾到哪，进度看得见 | `motion_checkup` |
| **翻转卡片** `rotationY` | 正面转到侧边再换背面，两段各 150 毫秒 | `motion_flip` |
| **扇形菜单** `MotionCurve.delayed` | 按钮依次弹出，收起时一起回去 | `motion_fan_menu` |
| **滑动卡片堆** `Animatable + draggable` | 跟手拖动，松手后飞走或弹回，下面一张顶上来 | `motion_card_stack` |
| **Lottie 动画** `AppLottie` | 播放设计师导出的 .json 动画，三端原生渲染 | `lottie` |

<details><summary>示例代码</summary>

```kotlin
// 解锁车辆
HoldButton("长按解锁", icon = AppIcons.UNLOCK) { control(UNLOCK) }

// 充电中
WaveFill(percent / 100f, Modifier.fillMaxSize(), running = charging)
RollingText("$percent")

// 曲线与时长
Box(rememberNativeMotion(on, MotionCurve.Bouncy).graphicsLayer { translationX = if (on) 200.dp.toPx() else 0f })

// 依次入场
val group = rememberRevealGroup()
itemsIndexed(list) { i, item -> Reveal(index = i, group = group) { Card(item) } }

// 内容切换
ContentSwitch(step, forward = step > last) { StepContent(it) }

// 翻牌数字
RollingText("486")

// 操作反馈
BurstIcon(liked)
val shake = rememberShake(); Column(shake.modifier) { … }; shake.shake()
ResultMark(success = true)

// 飞入购物车
val fly = rememberFlyState()
Image(Modifier.then(fly.anchor("item")))
FlyLayer(fly)
scope.launch { fly.fly("item", "cart") { Thumb() }; count++ }

// 扩散光圈
PulseRings(running = searching) { AppIcon(AppIcons.BLUETOOTH) }

// 行驶中
key(speed) { NativeLoop(700, layer = { t -> translationX = -period.toPx() * (1 - t) }) { RoadDashes() } }

// 空调送风
key(level) { NativeLoop(900, layer = { t -> rotationZ = 360f * t }) { Fan() } }

// 车辆体检
Box(Modifier.fillMaxSize().then(rememberNativeMotion(done)).graphicsLayer { translationX = size.width * done / total }) { ScanLine() }

// 翻转卡片
Box(rememberNativeMotion(back, if (back) MotionCurve.Accelerate.withDuration(150) else MotionCurve.Smooth.withDuration(150).delayed(150))
    .graphicsLayer { rotationY = if (back) 90f else 0f }) { Front() }

// 扇形菜单
rememberNativeMotion(open, if (open) MotionCurve.Bouncy.delayed(i * 40) else MotionCurve.Quick)

// 滑动卡片堆
val x = remember { Animatable(0f) }
Modifier.draggable(rememberDraggableState { scope.launch { x.snapTo(x.value + it) } }, Orientation.Horizontal, onDragStopped = { settle() })

// Lottie 动画
AppLottie("lottie/charging.json", Modifier.size(120.dp))
AppLottie("lottie/success.json", Modifier.size(96.dp), loop = false, onFinish = { Router.back() })
```
</details>
<!-- catalog:end -->

## 浮层怎么用
页面里取 `val overlay = LocalOverlay.current`，不要自己画弹窗。挂起函数在 `rememberSafeScope()` 里调用；页面销毁时未完成的弹窗按「取消」返回。

| `OverlayController` 方法 | 返回 |
|---|---|
| `toast(text)` / `toastSuccess(text)` / `toastError(text)` | 屏幕居中提示，连续调用只显示最后一条 |
| `suspend withLoading(text) { }` | 加载遮罩，块结束自动关闭 |
| `suspend confirm(title, message, confirmText, cancelText, destructive)` | `Boolean`；`cancelText = null` 只显示一个按钮 |
| `suspend prompt(title, initial, placeholder)`；校验、字数、允许清空（`allowEmpty`）用 `prompt(PromptSpec(..))` | `String?` |
| `suspend actionSheet(actions, title)` | 选中下标，取消为 `null` |
| `previewImages(urls, index)` | 全屏图片预览 |

**一个页面同一时刻只弹一个**（`core/overlay/PromptQueue`），从高到低：

| `PromptPriority` | 用在 | 规则 |
|---|---|---|
| `BLOCKING` | 必须升级 | 等用户处理完正在看的那个，然后插到最前 |
| `USER`（默认） | 用户操作引出来的确认、输入、菜单 | 不会被打断 |
| `NOTICE` | 可选升级、功能引导 | 页面看不见时先不弹 |
| `PROMOTION` | 活动图（`overlay.imagePopup` 自带） | 同上；正在显示时别的来了就让位，按关闭处理 |

App 主动弹的要传 `rule = PromptRule(PromptPriority.NOTICE, key, valid, onShown)`：`key` 相同的不重复弹，`valid` 在轮到它时再问一次要不要弹，`onShown` 用来计次数和曝光。让位、页面销毁都按「取消」返回，不会替用户点确定。隐私协议是整页拦住，同意之前别的弹窗都不出现。系统权限只在用户点了要用它的功能时申请，不在启动时弹。

用 `visible: Boolean` 控制显示的组件（`AppBottomSheet`、`AppDialog`、`DatePickerSheet` 等）要一直留在组合里，不要写成 `if (show) XxxSheet(…)`，否则没有退场动画。

## 图片解码
所有图片都用 `AppImage`，三端按它的显示大小解码，业务不用管尺寸、缓存和取消错位：

| 用途 | 写法 |
|---|---|
| 头像、封面、宫格 | 给固定大小或比例，什么都不用加；裁剪铺满显示中间一块 |
| 大图、长图、要放大看的 | `zoom = 3`（大图预览已经这样写）；整图等比显示 |
| 动图 | 地址以 `.gif` 结尾的，所在 Tab 看不见时停掉；其他格式的动图会一直播放 |

- 小图不放大；一张图最多解码成约 1200 万像素（48 MB）。高度由图片撑开时还不知道大小，只受这个上限限制，所以列表里尽量给比例。
- 服务器能裁剪图片时，地址里直接带小尺寸，更省流量；不能裁剪就靠上面的本地缩放，流量不变、内存省下来。
- 控件之后变大（例如折叠屏展开）不会重新解码。
- 地址变了，上一张即使后到也不会显示；已经开始的下载不中断，留在缓存里。

协议（`uikit/util/DecodeSize.kt`，绘制前写到图片控件上）：

| 端 | 属性 | 实现 |
|---|---|---|
| Android | `imageParams` = `{"width","height","zoom"}` | `KRImageAdapter`：Glide，宽高用控件自己的，只读 `zoom` |
| iOS | 同上，宽高是像素 | `KRImageHandler`：SDWebImage 限制总像素，为控件面积的 4 倍；比例超过控件 4 倍的长图裁剪显示时偏软 |
| 鸿蒙 | `decodeToView` = `1`，`zoom` 大于 1 时不传 | `view_props.cpp`：打开 ArkUI 的 `autoResize`；要放大看的图按原图解码，没有总像素上限 |

加载情况按页面汇总成 `perf_image`，见 [perf](perf.md)。

## 数据加载
| 接口 | 说明 |
|---|---|
| `rememberResource(vararg keys) { suspend → AppResult<T> }` | 进页面加载单个对象，`keys` 变化时清空并重新加载 |
| `rememberResourceFlow(vararg keys) { Flow<AppResult<T>> }` | 配合 `cache.load` 的「先缓存后网络」 |
| `Resource.value / error / loadState / reload() / update(v)` | `loadState` 直接给 `StateView`；已有数据时刷新失败不清空 |
| `StateView(state, onRetry, loading = { 骨架屏 }) { }` | 加载中 / 空 / 错误 / 内容 |

城市数据：`core.region` 的 `BuiltinRegions`（34 个省级行政区 + 地级市，部分城市带区县）。需要完整三级数据时实现 `RegionDataSource` 传给 `CityPickerSheet(source = …)`。
服务端下发的图标 key 用 `AppIcons.of(key)`，未知 key 返回默认图标。
