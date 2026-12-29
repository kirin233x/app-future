package com.carai.app.ui.toolbox.catalog

import com.carai.app.uikit.components.AppDrawer
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BackTop
import com.carai.app.uikit.components.DrawerSide
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.IndexBar
import com.carai.app.uikit.components.LinkedSection
import com.carai.app.uikit.components.LinkedSections
import com.carai.app.uikit.components.PagedEntryGrid
import com.carai.app.uikit.components.Pagination
import com.carai.app.uikit.components.SectionNav
import com.carai.app.uikit.components.SideBar
import com.carai.app.uikit.components.StepItem
import com.carai.app.uikit.components.Steps
import com.carai.app.uikit.components.SubHeader
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.TabBarStyle
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.components.TabScaffold
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.TreeView
import com.carai.app.uikit.icons.AppIcons

private val tabs = listOf(
    TabItem("home", "首页", AppIcons.HOME), TabItem("msg", "消息", AppIcons.MESSAGE, badge = "3"),
    TabItem("car", "爱车", AppIcons.TAB_CAR), TabItem("service", "服务", AppIcons.TAB_SERVICE, badge = ""), TabItem("me", "我的", AppIcons.TAB_ME),
)

/** 导航 */
internal val navigationDemos = DemoGroup("导航", listOf(
    ComponentDemo("tabbar", "底部标签栏", "TabBar", AppIcons.LAYERS, "玻璃胶囊，内容从下面透过去；彩色主题包带流动光晕；上滑浏览自动收起",
        code = "TabScaffold(tabs, bottomInset) { key ->\n    val list = rememberLazyListState()\n    TabBarScrollEffect(list)   // 随滚动收起\n    LazyColumn(state = list, contentPadding = PaddingValues(\n        bottom = TabBarDefaults.contentBottom(TabBarStyle.FLOATING, bottomInset).dp)) { … }\n}\n// 右侧单独的圆钮：TabScaffold(tabs, bottomInset, action = TabAction(AppIcons.SPARKLE, \"助手\") { … })") {
        DemoSection("悬浮（滚动色块试试）", plain = true) { TabBarStage(tabs) }
        DemoSection("右侧单独的圆钮（助手、扫码）", plain = true) { TabBarWithAction(tabs.take(4)) }
        DemoSection("三项 / 关闭模糊", plain = true) { TabBarOnly(tabs.take(3), blur = false) }
        DemoSection("平铺变体", plain = true) { TabBarOnly(tabs, TabBarStyle.FLAT) }
    },
    ComponentDemo("topbar", "顶部导航栏", "TopBar", AppIcons.DEVICE, "标题居中不压按钮，支持副标题、多操作、滚动渐显与编辑态",
        code = "AppTopBar(\"订单\", topInset, actions = listOf(\n    TopBarAction(\"搜索\", AppIcons.SEARCH) { … }))") { TopBarDemo() },
    ComponentDemo("tabs", "标签页", "Tabs", AppIcons.TEXT, "下划线 / 胶囊两种样式，指示器跟随翻页进度",
        code = "TabPager(listOf(\"推荐\", \"关注\"), badges = mapOf(1 to \"\")) { page -> … }") { TabsDemo() },
    ComponentDemo("sidebar", "侧边栏与锚点", "SideBar", AppIcons.MENU, "左侧分类或吸顶 Tab，与内容双向联动",
        code = "LinkedSections(listOf(LinkedSection(\"座椅\", seats), …), nav = SectionNav.SIDE) { Row(it) }") { SideBarDemo() },
    ComponentDemo("drawer", "抽屉", "Drawer", AppIcons.EXPORT, "左 / 右侧滑面板，遮罩渐变，可拖动关闭",
        code = "Box {\n    Page()\n    AppDrawer(open, { open = false }, DrawerSide.RIGHT) { … }\n}") { DrawerDemo() },
    ComponentDemo("steps", "步骤条", "Steps", AppIcons.ROUTE, "横向 / 纵向 / 出错态，以及带上一步、下一步的步骤导航器",
        code = "Steps(listOf(StepItem(\"提交\"), StepItem(\"审核\")), current = 1)\nStepNavigator(items, step, { step = it }, onFinish = { … }) { … }") { StepsDemo() },
    ComponentDemo("pagination", "分页", "Pagination", AppIcons.HASH, "页码与圆点指示器", code = "Pagination(page, totalPages = 20) { page = it }\nPageDots(count) { pager.currentPage + pager.currentPageOffsetFraction }") { PaginationDemo() },
    ComponentDemo("indexbar", "字母索引", "IndexBar", AppIcons.SORT, "按住滑动跟手选择，弹出字母气泡",
        code = "IndexBar(letters, current) { scope.launch { list.scrollToItem(indexOf(it)) } }") { IndexBarDemo() },
    ComponentDemo("tree", "树形视图", "TreeView", AppIcons.FOLDER, "多级展开，箭头旋转、高度过渡",
        code = "TreeView(nodes, expanded, { expanded = it }, selected) { selected = it.key }") { TreeDemo() },
    ComponentDemo("subheader", "子标题", "SubHeader", AppIcons.FILE, "列表分组的小标题，可带操作或折叠箭头", code = "SubHeader(\"最近使用\", action = \"清空\") { clear() }") { SubHeaderDemo() },
    ComponentDemo("grid", "宫格", "EntryGrid", AppIcons.GRID, "图标入口（中性圆底），支持角标、彩色图标与分页",
        code = "PagedEntryGrid(entries, rows = 2) { openLink(it.key) }") { EntryGridDemo() },
    ComponentDemo("backtop", "返回顶部", "BackTop", AppIcons.TO_TOP, "滚动一段后弹出", code = "BackTop(list, Modifier.align(Alignment.BottomEnd).padding(16.dp))") { BackTopDemo() },
))
