package com.carai.app.ui.demo

import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppError
import com.carai.app.core.util.Formats
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.ActionButton
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.Banner
import com.carai.app.uikit.components.BannerItem
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.CountdownButton
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.ErrorView
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.RatingBar
import com.carai.app.uikit.components.RingProgress
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.SectionHeader
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagStyle
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 车控 App 组件演示：首页 / 社区 / 商城 / 爱车 / 服务会用到的通用组件（只依赖 uikit） */
@Page(Pages.DEMO_WIDGETS)
internal class WidgetsDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val images = remember { (1..6).map { "https://picsum.photos/seed/carai$it/600/400" } }

        DemoScaffold("车控 App 组件", topInset, bottomInset) {
            section("搜索 / 通知 / 分区标题") {
                var q by remember { mutableStateOf("") }
                SearchBar("", {}, placeholder = "搜索车型、帖子、商品（假搜索框）", onClick = { overlay.toast("跳转搜索页") })
                SearchBar(q, { q = it }, placeholder = "可输入的搜索框")
                NoticeBar("车辆将于今晚 02:00 进行 OTA 升级，请保持车辆停放", onClick = { overlay.toast("查看详情") })
                SectionHeader("精选好物", subtitle = "车主都在买", onMore = { overlay.toast("更多") })
            }
            section("Banner / 宫格入口") {
                Banner(images.take(4).mapIndexed { i, u -> BannerItem(u, link = "carai://demo/$i", title = "活动 ${i + 1}") }) { overlay.toast(it.title ?: "") }
                EntryGrid(
                    listOf(
                        EntryItem("maint", "预约保养", AppIcons.WRENCH),
                        EntryItem("charge", "充电地图", AppIcons.CHARGE, badge = ""),
                        EntryItem("rescue", "道路救援", AppIcons.PHONE),
                        EntryItem("store", "门店", AppIcons.LOCATION),
                        EntryItem("test", "预约试驾", AppIcons.CAR, badge = "新"),
                        EntryItem("tire", "轮胎", AppIcons.TIRE),
                        EntryItem("key", "数字钥匙", AppIcons.KEY),
                        EntryItem("more", "更多", AppIcons.MORE, badge = "3"),
                    ),
                ) { overlay.toast(it.title) }
            }
            section("控车：环形电量 / 操作按钮") {
                var locked by remember { mutableStateOf(true) }
                var loading by remember { mutableStateOf(false) }
                var ac by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    RingProgress(0.72f, size = 110.dp, sweep = 270f, color = AppColors.success) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("72%", style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                            Text("续航 ${Formats.mileage(486.0)}", style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("充电中 · 预计 45 分钟充满", style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody))
                        ProgressBar(0.72f, color = AppColors.success)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    ActionButton(if (locked) AppIcons.LOCK else AppIcons.UNLOCK, if (locked) "已锁车" else "已解锁", active = !locked, loading = loading) {
                        scope.launch { loading = true; delay(1200); locked = !locked; loading = false }
                    }
                    ActionButton(AppIcons.AC, "空调", active = ac) { ac = !ac }
                    ActionButton(AppIcons.WINDOW, "车窗") { overlay.toast("车窗") }
                    ActionButton(AppIcons.HORN, "寻车", enabled = false) {}
                }
            }
            section("开关 / 步进器 / 滑块 / 分段") {
                var protect by remember { mutableStateOf(true) }
                var temp by remember { mutableStateOf(24.0) }
                var seat by remember { mutableStateOf(0.3f) }
                var seg by remember { mutableStateOf(0) }
                SwitchItem("高温保护", protect, { protect = it }, description = "车内温度过高时自动开启空调")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("空调温度", Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
                    Stepper(temp, { temp = it }, min = 16.0, max = 32.0, step = 0.5, format = { Formats.temperature(it) })
                }
                Text("座椅加热 ${Formats.percent(seat.toDouble())}", style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                AppSlider(seat, { seat = it }, steps = 2)
                SegmentedControl(listOf("经济", "舒适", "运动"), seg, Modifier.fillMaxWidth()) { seg = it }
            }
            section("标签 / 胶囊 / 价格 / 评分") {
                var sel by remember { mutableStateOf(setOf(0)) }
                var multi by remember { mutableStateOf(setOf<Int>()) }
                var rate by remember { mutableStateOf(4) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag("官方"); Tag("新品", color = AppColors.danger); Tag("#自驾游", color = AppColors.success, style = TagStyle.OUTLINE)
                }
                ChipGroup(listOf("星辰银", "曜石黑", "冰川白", "极光绿（缺货）"), sel, { sel = it }, disabled = setOf(3))
                ChipGroup(listOf("露营", "自驾", "改装", "充电", "用车心得"), multi, { multi = it }, multiSelect = true)
                PriceText(129_900, originalCents = 159_900)
                PriceText(9_900, points = 2000, size = AppFonts.title)
                RatingBar(rate, onRate = { rate = it })
            }
            section("头像 / 九宫格 / 图片预览") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(null, "CarAI"); Avatar(images[0], size = 40.dp); Text("点击图片可预览", style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                }
                ImageGrid(images) { overlay.previewImages(images, it) }
            }
            section("ActionSheet / 输入") {
                var text by remember { mutableStateOf("") }
                SectionHeader("操作菜单", moreText = "打开", onMore = {
                    scope.launch {
                        val i = overlay.actionSheet(listOf(SheetAction("分享"), SheetAction("举报"), SheetAction("删除", destructive = true)), "帖子操作")
                        overlay.toast(if (i == null) "取消" else "选择了 $i")
                    }
                })
                AppTextArea(text, { text = it }, "分享你的用车故事…", maxLength = 200)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("验证码", Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
                    CountdownButton(seconds = 10) { delay(500); overlay.toast("已发送"); true }
                }
            }
            section("空态 / 错误态") {
                EmptyView("还没有发布过帖子", Modifier.height(160.dp))
                ErrorView(AppError.Network("timeout").userMessage, Modifier.height(160.dp)) { overlay.toast("重试") }
            }
        }
    }
}
