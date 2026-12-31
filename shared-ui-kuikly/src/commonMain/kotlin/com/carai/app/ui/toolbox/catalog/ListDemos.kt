package com.carai.app.ui.toolbox.catalog

import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.components.RefreshList
import com.carai.app.ui.common.HintText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.paging.AppendStatus
import com.carai.app.core.paging.PageSource
import com.carai.app.core.paging.Paginator
import com.carai.app.core.paging.PagingState
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.moved
import com.carai.app.uikit.components.AdaptiveGrid
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.CardVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.GridRow
import com.carai.app.uikit.components.GroupHeader
import com.carai.app.uikit.components.GroupedList
import com.carai.app.uikit.components.ListGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LoadMoreFooter
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.RefreshIndicator
import com.carai.app.uikit.components.ReorderableColumn
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.uikit.components.SwipeAction
import com.carai.app.uikit.components.SwipeActionItem
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.WaterFlow
import com.carai.app.uikit.components.rememberSwipeActionGroup
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun SwipeActionDemo() {
    val overlay = LocalOverlay.current
    val group = rememberSwipeActionGroup()
    val all = listOf("充电完成提醒", "预约保养成功", "家人已接受钥匙授权", "本月用车报告")
    var items by remember { mutableStateOf(all) }
    DemoSection("左滑试试", plain = true) {
        CellGroup {
            items.forEachIndexed { i, name ->
                key(name) {
                    SwipeAction(
                        name, group,
                        listOf(
                            SwipeActionItem("置顶", AppColors.warning, AppIcons.UPLOAD) { items = listOf(name) + (items - name) },
                            SwipeActionItem("删除", AppColors.danger, AppIcons.DELETE) { items = items - name },
                        ),
                        dividerIndent = 52.dp,
                    ) { ListItem(name, "10:2$i", icon = AppIcons.MESSAGE, onClick = { overlay.toast(name) }) }
                }
            }
        }
        if (items.size < all.size) Tag("恢复", size = TagSize.LARGE, pill = true, onClick = { items = all })
    }
}

/** 列表类组件自己会滚动，放进固定高度的框里演示 */
@Composable
private fun ListFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).border(0.5.dp, AppColors.divider, RoundedCornerShape(AppDimens.radiusCard))) { content() }
}

@Composable
internal fun GroupedListDemo() {
    val groups = remember {
        listOf(
            "B" to listOf("北京", "保定", "包头", "宝鸡"), "C" to listOf("成都", "重庆", "长沙", "长春", "常州"), "G" to listOf("广州", "贵阳", "桂林"),
            "H" to listOf("杭州", "合肥", "哈尔滨", "海口"), "S" to listOf("上海", "深圳", "苏州", "沈阳", "石家庄"),
        ).map { ListGroup(it.first, it.second) }
    }
    DemoSection("通栏", plain = true) { ListFrame { GroupedList(groups, key = { it }) { ListItem(it) } } }
    DemoSection("圆角卡片 + 自定义标题", plain = true) {
        ListFrame {
            GroupedList(groups, key = { it }, cardStyle = true, contentPadding = PaddingValues(horizontal = AppDimens.space3), header = { GroupHeader(it.title, trailing = "${it.items.size} 个城市") }) { ListItem(it, onClick = {}) }
        }
    }
}

@Composable
internal fun RefreshListDemo() {
    var count by remember { mutableStateOf(0) }
    val data = rememberResource { delay(800); AppResult.Success(++count) }
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        RefreshList(data.refreshing, data::reload, verticalSpacing = 8.dp) {
            item { HintText("请求了 ${data.value ?: 0} 次，下拉再请求一次") }
            items(6) { Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(AppColors.subtleBg)) }
        }
    }
}

@Composable
internal fun PagingListDemo() {
    val scope = rememberSafeScope()
    // 第 3 页第一次加载故意失败，用来看重试
    val paginator = remember {
        var failed = false
        Paginator(scope, pageSize = 10, keyOf = { it }, source = PageSource.byPageNumber<Int> { page, size ->
            delay(900)
            if (page == 3 && !failed) { failed = true; AppResult.Failure(AppError.Platform("demo", "加载失败")) }
            else AppResult.Success(List(if (page >= 4) 3 else size) { (page - 1) * size + it + 1 })
        })
    }
    LaunchedEffect(Unit) { paginator.refresh() }
    DemoSection("下拉刷新 / 滑到底加载", plain = true) {
        ListFrame { PagingList(paginator, key = { it }, contentPadding = PaddingValues(AppDimens.space3), verticalSpacing = AppDimens.space2) { AppCard { ListLine(it) } } }
    }
    DemoSection("底部状态") {
        listOf(AppendStatus.LOADING, AppendStatus.ERROR, AppendStatus.END).forEach { LoadMoreFooter(PagingState<Int>(append = it)) {} }
    }
    DemoSection("刷新头") {
        listOf(0.4f, 1f).forEach { p -> RefreshIndicator({ p }, false) }
        RefreshIndicator({ 0f }, true)
    }
}

@Composable
private fun ListLine(n: Int) = Text("第 $n 条", color = AppColors.textPrimary, fontSize = AppFonts.body)

@Composable
internal fun WaterFlowDemo() {
    DemoSection("页面内的瀑布流", plain = true) {
        WaterFlow {
            listOf(150, 110, 180, 130, 96, 160).forEachIndexed { i, h ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.cardBg)) {
                    AppImage(DemoImages[i], Modifier.fillMaxWidth().height(h.dp))
                    Text(if (i % 2 == 0) "雪天开车的五个小技巧，第三个最容易忽略" else "露营装备清单", Modifier.padding(AppDimens.space3), color = AppColors.textPrimary, fontSize = AppFonts.caption, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
internal fun ReorderDemo() {
    var items by remember { mutableStateOf(listOf("车辆状态" to AppIcons.CAR, "快捷控车" to AppIcons.LOCK, "附近充电" to AppIcons.CHARGING_STATION, "行程记录" to AppIcons.ROUTE, "用车报告" to AppIcons.CHART)) }
    DemoSection("首页卡片顺序", plain = true) {
        ReorderableColumn(items, { it.first }, { from, to -> items = items.moved(from, to) }, spacing = AppDimens.space2) { (name, icon), handle, dragging ->
            AppCard(variant = if (dragging) CardVariant.ELEVATED else CardVariant.FILLED, contentPadding = PaddingValues(horizontal = AppDimens.space4)) {
                ListItem(name, icon = icon, trailing = { Box(handle.size(AppDimens.touchTarget), contentAlignment = Alignment.CenterEnd) { AppIcon(AppIcons.MENU, tint = AppColors.textSecondary) } })
            }
        }
    }
    DemoSection("当前顺序") { Text(items.joinToString(" → ") { it.first }, color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 20.sp) }
}

@Composable
internal fun GridDemo() {
    DemoSection("栅格 span（窄屏 12 / 6 / 4 格）", plain = true) {
        GridRow {
            GridCell("12", Modifier.span(12, 6, 4)); GridCell("6", Modifier.span(6)); GridCell("6", Modifier.span(6))
            repeat(3) { GridCell("4", Modifier.span(4, 2, 1)) }
            GridCell("8", Modifier.span(8, 4)); GridCell("4", Modifier.span(4, 2))
        }
    }
    DemoSection("自适应网格：每项至少 150", plain = true) {
        AdaptiveGrid(150.dp) {
            listOf("空调已关闭", "车窗全部关好", "哨兵模式已开启，可在应用里查看停车期间的录像", "胎压正常").forEach { AppCard { Text(it, color = AppColors.textBody, fontSize = AppFonts.caption, lineHeight = 18.sp) } }
        }
    }
    DemoSection("分栏：窄屏滑动切换，宽屏左右并排", plain = true) {
        var picked by remember { mutableStateOf<String?>(null) }
        var last by remember { mutableStateOf("") }
        Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
            SplitLayout(picked != null, Modifier.fillMaxWidth(), list = {
                CellGroup { listOf("车辆", "钥匙", "隐私").forEach { t -> ListItem("$t 设置", onClick = { picked = t; last = t }) } }
            }, detail = {
                Column(Modifier.fillMaxWidth().height(170.dp).background(AppColors.cardBg).padding(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    Text("$last 设置详情", color = AppColors.textPrimary, fontSize = AppFonts.subtitle, fontWeight = FontWeight.Bold)
                    Tag("返回列表", size = TagSize.LARGE, icon = AppIcons.BACK, onClick = { picked = null })
                }
            })
        }
    }
}

@Composable
private fun GridCell(text: String, modifier: Modifier) {
    Box(modifier.height(40.dp).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.brandSoft), contentAlignment = Alignment.Center) { Text(text, color = AppColors.brand, fontSize = AppFonts.caption) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowDemo() {
    DemoSection("自动换行") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            listOf("自驾游", "充电", "洗车", "智能驾驶", "露营", "冬季用车", "改装", "亲子出行", "新手上路", "车机技巧").forEach { Tag(it, size = TagSize.LARGE, pill = true, icon = AppIcons.HASH, color = AppColors.textBody) }
        }
    }
}
