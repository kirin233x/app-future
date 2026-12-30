package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.Accordion
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.Banner
import com.carai.app.uikit.components.BannerItem
import com.carai.app.uikit.components.CardVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.Collapse
import com.carai.app.uikit.components.HorizontalCards
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.Swiper
import com.carai.app.uikit.components.SwiperIndicator
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 容器与列表 */
internal val containerDemos = DemoGroup("容器与列表", listOf(
    ComponentDemo("card", "卡片", "Card", AppIcons.ID_CARD, "标题、副标题、右侧操作，描边 / 投影 / 渐变",
        code = "AppCard(\"我的车辆\", action = \"管理\", onAction = { }) { … }\nAppCard(variant = CardVariant.ELEVATED) { … }") { CardDemo() },
    ComponentDemo("swiper", "轮播", "Swiper / Banner", AppIcons.IMAGE, "自动播放、首尾循环、露出两侧、缩放；布局切换后可接着看原来那页",
        code = "Banner(items, showTitle = true) { open(it.link) }\nSwiper(count, Modifier.height(160.dp), peek = 24.dp, sideScale = 0.92f) { i -> … }") { SwiperDemo() },
    ComponentDemo("horizontal_cards", "横划卡", "HorizontalCards", AppIcons.LAYERS, "横向滑动，松手吸附到卡片起点",
        code = "HorizontalCards(items.size, itemWidth = 240.dp) { i -> CardView(items[i]) }") { HorizontalCardsDemo() },
    ComponentDemo("collapse", "折叠面板", "Collapse / Accordion", AppIcons.ARROW_DOWN, "高度动画、箭头旋转，手风琴同时只开一个",
        code = "Collapse(\"配送说明\", open, { open = it }) { … }\nAccordion(titles, index, { index = it }) { i -> Text(answers[i]) }") { CollapseDemo() },
    ComponentDemo("swipe_action", "滑动操作", "SwipeAction", AppIcons.DELETE, "左滑露出删除、置顶，打开一个收起另一个",
        code = "val group = rememberSwipeActionGroup()\nSwipeAction(id, group, listOf(SwipeActionItem(\"删除\", AppColors.danger) { })) { ListItem(…) }") { SwipeActionDemo() },
    ComponentDemo("grouped_list", "分组列表", "GroupedList", AppIcons.SORT, "组标题吸顶，被下一组顶走",
        code = "GroupedList(groups, key = { it.id }) { ListItem(it.name) }") { GroupedListDemo() },
    ComponentDemo("refresh_list", "下拉刷新", "RefreshList", AppIcons.REFRESH, "不分页的页面用：进页面用已有的数据，下拉才重新请求",
        code = "val models = rememberKept(graph.carSale.models)\nRefreshList(models.refreshing, models::reload) { items(models.value.orEmpty()) { … } }") { RefreshListDemo() },
    ComponentDemo("paging_list", "刷新与加载", "PagingList", AppIcons.REFRESH, "下拉刷新、滑到底加载更多、失败重试、没有更多",
        code = "PagingList(paginator, key = { it.id }) { ItemView(it) }") { PagingListDemo() },
    ComponentDemo("water_flow", "瀑布流", "WaterFlow", AppIcons.GRID, "不等高内容双列排布，自动填最短的一列",
        code = "WaterFlow { items.forEach { CardView(it) } }\nPagingStaggeredGrid(paginator, key = { it.id }) { CardView(it) }") { WaterFlowDemo() },
    ComponentDemo("reorder", "拖拽排序", "ReorderableColumn", AppIcons.MENU, "按住右侧手柄拖动，其他项实时让位",
        code = "ReorderableColumn(items, { it.id }, { a, b -> items = items.moved(a, b) }) { item, handle, _ -> … }") { ReorderDemo() },
    ComponentDemo("grid_row", "栅格与分栏", "GridRow / SplitLayout", AppIcons.SLIDERS, "按宽度断点决定列数，兼顾折叠屏和平板",
        code = "GridRow { Card(Modifier.span(compact = 12, medium = 6, expanded = 4)) }\nAdaptiveGrid(minItemWidth = 150.dp) { … }\nSplitLayout(showDetail, list = { }, detail = { })") { GridDemo() },
    ComponentDemo("adaptive", "折叠屏与大屏", "LocalWindowInfo / TabletopLayout", AppIcons.FULLSCREEN, "侧边导航、双栏、折痕避让；切换设备看布局怎么变",
        code = "val window = LocalWindowInfo.current\nif (window.canSplit) TwoPane() else OnePane()\nwindow.posture   // FLAT / TABLETOP / BOOK\nLazyColumn(contentPadding = readablePadding()) { … }\nTabletopLayout(top = { Video() }, bottom = { Controls() })") { AdaptiveDemo() },
    ComponentDemo("flow_row", "流式布局", "FlowRow", AppIcons.HASH, "放不下自动换行（Kuikly 自带，uikit 不再封装）",
        code = "FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { Tag(it) } }") { FlowRowDemo() },
))

@Composable
private fun Body(text: String) = Text(text, color = AppColors.textBody, fontSize = AppFonts.caption, lineHeight = 20.sp)

@Composable
private fun CardDemo() {
    val overlay = LocalOverlay.current
    DemoSection("标题与操作", plain = true) {
        AppCard("我的车辆", action = "管理", onAction = { overlay.toast("管理") }) { Body("卡片内容与标题左对齐，块与块之间间距 12。") }
        AppCard("本周用车", subtitle = "12 月 16 日 – 12 月 22 日", onClick = { overlay.toast("整卡可点") }) { Body("整张卡片可点，按下变底色。") }
        AppCard { Body("没有标题的卡片。") }
    }
    DemoSection("样式", plain = true) {
        AppCard("描边", variant = CardVariant.OUTLINED) { Body("和背景同色，或多张卡片紧挨时使用。") }
        AppCard("投影", variant = CardVariant.ELEVATED) { Body("需要浮起来的重点卡片；深色模式改用描边。") }
        AppCard(brush = Brush.linearGradient(listOf(Color(0xFF2B3A67), Color(0xFF5C7AEA)))) {
            Text("车主会员", color = Color.White, fontSize = AppFonts.title, fontWeight = FontWeight.Bold)
            Text("有效期至 2027-12-23", color = Color.White.copy(alpha = 0.75f), fontSize = AppFonts.caption)
        }
    }
}

private val banners = listOf("冬季用车指南", "新车主礼遇", "周末自驾活动", "充电优惠").mapIndexed { i, t -> BannerItem(DemoImages[i], title = t) }

@Composable
private fun SwiperDemo() {
    val overlay = LocalOverlay.current
    DemoSection("图片轮播", plain = true) { Banner(banners, showTitle = true) { overlay.toast(it.title ?: "") } }
    DemoSection("卡片式：露出两侧 + 缩放", plain = true) { Banner(banners, peek = 28.dp, aspectRatio = 2.2f, autoPlayMs = 0) }
    DemoSection("数字指示器 / 条形指示器", plain = true) {
        Banner(banners, indicator = SwiperIndicator.NUMBER, autoPlayMs = 0)
        Banner(banners, indicator = SwiperIndicator.BAR, autoPlayMs = 0)
    }
    DemoSection("自定义内容，指示器在外，不循环", plain = true) {
        Swiper(3, Modifier.height(116.dp), loop = false, spacing = AppDimens.space3, indicatorOutside = true) { i ->
            AppCard("步骤 ${i + 1}", Modifier.fillMaxHeight()) { Body(listOf("打开车门，坐进主驾", "踩下刹车，按启动键", "挂 D 挡，松开刹车")[i]) }
        }
    }
}

@Composable
private fun HorizontalCardsDemo() {
    DemoSection("内容推荐", plain = true) {
        HorizontalCards(6, itemWidth = 220.dp, contentPadding = PaddingValues(0.dp)) { i ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
                AppImage(DemoImages[i], Modifier.fillMaxWidth().height(120.dp))
                Column(Modifier.padding(AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    Text("周末去哪儿 · ${i + 1}", color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text("${(i + 1) * 23} 人想去", color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
                }
            }
        }
    }
    DemoSection("小卡片", plain = true) {
        HorizontalCards(10, itemWidth = 104.dp, contentPadding = PaddingValues(0.dp), spacing = AppDimens.space2) { i ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.cardBg).padding(AppDimens.space3)) {
                Statistic("第 ${i + 1} 天", 20.0 + i * 3, unit = "km", size = AppFonts.title)
            }
        }
    }
}

@Composable
private fun CollapseDemo() {
    var a by remember { mutableStateOf(true) }
    var b by remember { mutableStateOf(false) }
    var faq by remember { mutableIntStateOf(0) }
    DemoSection("折叠面板", plain = true) {
        CellGroup {
            Collapse("配送说明", a, { a = it }, icon = AppIcons.PACKAGE) { Body("现货商品 48 小时内发出，大件商品由专人送货上门并安装。") }
            Collapse("发票信息", b, { b = it }, icon = AppIcons.FILE, value = "电子发票") { Body("订单完成后可在「我的订单」中申请，支持个人和企业抬头。") }
            Collapse("暂不支持", false, {}, enabled = false, icon = AppIcons.LOCK) {}
        }
    }
    DemoSection("手风琴", plain = true) {
        val qa = listOf("怎样绑定车辆？" to "在「爱车」页点击绑定，扫描车机上的二维码即可。", "蓝牙钥匙连不上怎么办？" to "确认手机蓝牙已打开并靠近车辆，仍然无法连接时，请删除钥匙后重新添加。新添加的钥匙需要在车内完成一次激活。", "可以授权给家人吗？" to "可以，最多授权 5 人，随时可以收回。")
        Accordion(qa.map { it.first }, faq, { faq = it }) { Body(qa[it].second) }
    }
}
