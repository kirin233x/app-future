package com.carai.app.ui.toolbox.catalog

import com.carai.app.uikit.components.ButtonVariant
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppDrawer
import com.carai.app.uikit.components.BackTop
import com.carai.app.uikit.components.DrawerSide
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.IndexBar
import com.carai.app.uikit.components.LinkedSection
import com.carai.app.uikit.components.LinkedSections
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PageDots
import com.carai.app.uikit.components.PagedEntryGrid
import com.carai.app.uikit.components.Pagination
import com.carai.app.uikit.components.SectionNav
import com.carai.app.uikit.components.StepItem
import com.carai.app.uikit.components.StepNavigator
import com.carai.app.uikit.components.Steps
import com.carai.app.uikit.components.SubHeader
import com.carai.app.uikit.components.TreeNode
import com.carai.app.uikit.components.TreeView
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun SideBarDemo() {
    val sections = remember {
        listOf("热门推荐" to 5, "充电装备" to 6, "车内用品" to 7, "露营出行" to 4, "养护清洁" to 6, "数码配件" to 5, "儿童安全" to 3)
            .mapIndexed { i, (t, n) -> LinkedSection(t, (1..n).map { "$t $it" }, badge = if (i == 1) "新" else null) }
    }
    listOf(SectionNav.SIDE to "左侧分类 + 右侧联动", SectionNav.TOP to "吸顶锚点 Tab").forEach { (nav, title) ->
        DemoSection(title, plain = true) {
            DemoStage(340.dp) {
                LinkedSections(sections, Modifier.fillMaxSize(), nav) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(AppColors.subtleBg, RoundedCornerShape(AppDimens.radiusSmall)), contentAlignment = Alignment.Center) { AppIcon(AppIcons.PACKAGE, tint = AppColors.textSecondary) }
                        DemoText(it, Modifier.padding(start = AppDimens.space3))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DrawerDemo() {
    var side by remember { mutableStateOf(DrawerSide.LEFT) }
    var open by remember { mutableStateOf(false) }
    DemoSection("左 / 右抽屉（实际使用时盖住整页）", plain = true) {
        DemoStage(400.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    AppButton("左侧导航", Modifier.weight(1f)) { side = DrawerSide.LEFT; open = true }
                    AppButton("右侧筛选", Modifier.weight(1f), variant = ButtonVariant.Secondary) { side = DrawerSide.RIGHT; open = true }
                }
                repeat(3) { ColorCard(it, 72.dp) }
            }
            AppDrawer(open, { open = false }, side, width = 260.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    SubHeader(if (side == DrawerSide.LEFT) "我的车辆" else "筛选")
                    listOf("CarAI S1" to AppIcons.CAR, "CarAI X5" to AppIcons.CAR_FRONT, "添加车辆" to AppIcons.ADD).forEach { (t, icon) ->
                        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(icon, tint = AppColors.brand)
                            DemoText(t, Modifier.padding(start = AppDimens.space3))
                        }
                    }
                    AppButton("关闭", Modifier.fillMaxWidth().padding(top = AppDimens.space4), variant = ButtonVariant.Secondary) { open = false }
                }
            }
        }
    }
}

@Composable
internal fun StepsDemo() {
    val overlay = LocalOverlay.current
    DemoSection("步骤导航器") {
        var step by remember { mutableStateOf(1) }
        StepNavigator(listOf(StepItem("填写车架号"), StepItem("上传证件"), StepItem("完成绑定")), step, { step = it }, onFinish = { overlay.toast("绑定完成") }) { ColorCard(it, 88.dp) }
    }
    DemoSection("横向，带说明") { Steps(listOf(StepItem("下单", "12-01"), StepItem("付款", "12-01"), StepItem("发货", "预计明天"), StepItem("收货")), 2) }
    DemoSection("出错") { Steps(listOf(StepItem("提交资料"), StepItem("审核未通过", "照片不清晰"), StepItem("领取")), 1, error = true) }
    DemoSection("纵向") {
        Steps(listOf(StepItem("车辆到店", "12-01 09:20 已由服务顾问接车"), StepItem("检测完成", "共 32 项，发现 1 项需处理：左后轮胎压偏低，建议补气并检查气门嘴"), StepItem("维修中", "预计 16:30 完成"), StepItem("交车")), 2, vertical = true)
    }
}

@Composable
internal fun PaginationDemo() {
    DemoSection("页码（共 20 页）") { var p by remember { mutableStateOf(1) }; Pagination(p, 20) { p = it } }
    DemoSection("中间页 / 页数少") {
        var p by remember { mutableStateOf(10) }
        Pagination(p, 20) { p = it }
        var q by remember { mutableStateOf(2) }
        Pagination(q, 4) { q = it }
    }
    DemoSection("圆点（随翻页进度变化）") {
        val pager = rememberPagerState { 5 }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(100.dp)) { ColorCard(it, 100.dp) }
        PageDots(5, Modifier.align(Alignment.CenterHorizontally)) { pager.currentPage + pager.currentPageOffsetFraction }
    }
}

@Composable
internal fun IndexBarDemo() {
    val brands = remember { "ABCDFHJKLMNPQST".map { l -> l.toString() to (1..3).map { "$l 城市 $it" } } }
    val starts = remember { brands.runningFold(0) { a, b -> a + b.second.size + 1 } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val current by remember { derivedStateOf { brands[starts.indexOfLast { it <= list.firstVisibleItemIndex }.coerceIn(0, brands.lastIndex)].first } }
    DemoSection("按住右侧字母上下滑", plain = true) {
        DemoStage(380.dp) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 16.dp)) {
                brands.forEach { (l, names) ->
                    item { SubHeader(l) }
                    items(names) { DemoText(it, Modifier.padding(vertical = 12.dp)) }
                }
            }
            IndexBar(brands.map { it.first }, current, Modifier.align(Alignment.CenterEnd)) { l -> scope.launch { list.scrollToItem(starts[brands.indexOfFirst { it.first == l }]) } }
        }
    }
}

@Composable
internal fun TreeDemo() {
    var expanded by remember { mutableStateOf(setOf("music")) }
    var selected by remember { mutableStateOf<String?>("m1") }
    val nodes = remember {
        listOf(
            TreeNode("music", "音乐", listOf(TreeNode("m1", "公路旅行.mp3", icon = AppIcons.PLAY_CIRCLE, value = "4.2MB"), TreeNode("m2", "无损专辑", listOf(TreeNode("m21", "第一首.flac"), TreeNode("m22", "第二首.flac"))))),
            TreeNode("record", "行车记录", listOf(TreeNode("r1", "2026-12-01"), TreeNode("r2", "2026-12-02"))),
            TreeNode("manual", "用户手册.pdf"),
        )
    }
    DemoSection("车机文件") { TreeView(nodes, expanded, { expanded = it }, selected) { selected = it.key } }
}

@Composable
internal fun SubHeaderDemo() {
    var open by remember { mutableStateOf(true) }
    DemoSection("各种形态") {
        SubHeader("仅标题")
        SubHeader("最近使用", icon = AppIcons.HISTORY, action = "清空")
        SubHeader("可折叠分组", expanded = open) { open = !open }
        SubHeader("特别长的标题会被省略号截断不会把右侧操作挤出去", action = "查看全部")
    }
}

@Composable
internal fun EntryGridDemo() {
    val overlay = LocalOverlay.current
    val colors = listOf(null, AppColors.success, AppColors.warning, AppColors.danger)
    val names = listOf(
        "充电地图" to AppIcons.CHARGE, "维保预约" to AppIcons.WRENCH, "预约试驾" to AppIcons.CAR, "车辆控制" to AppIcons.KEY, "停车缴费" to AppIcons.PARKING, "道路救援" to AppIcons.RESCUE,
        "行车报告" to AppIcons.CHART, "权益中心" to AppIcons.CROWN, "数字钥匙" to AppIcons.FINGERPRINT, "优惠券" to AppIcons.COUPON, "附近门店" to AppIcons.STORE, "在线客服" to AppIcons.HEADSET,
    )
    val items = names.mapIndexed { i, (t, icon) -> EntryItem(t, t, icon, badge = when (i) { 0 -> ""; 2 -> "新"; 9 -> "12"; else -> null }) }
    DemoSection("基础") { EntryGrid(items.take(6)) { overlay.toast(it.title) } }
    DemoSection("分页 + 多彩") { PagedEntryGrid(items.mapIndexed { i, e -> e.copy(tint = colors[i % 4]) }) { overlay.toast(it.title) } }
    DemoSection("五列小图标") { EntryGrid(items.take(5), columns = 5, iconSize = 40.dp) { overlay.toast(it.title) } }
}

@Composable
internal fun BackTopDemo() {
    DemoSection("向上滚动色块", plain = true) {
        DemoStage(360.dp) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) { items((0 until 20).toList()) { ColorCard(it, 72.dp) } }
            BackTop(list, Modifier.align(Alignment.BottomEnd).padding(16.dp), showAfter = 3)
        }
    }
}
