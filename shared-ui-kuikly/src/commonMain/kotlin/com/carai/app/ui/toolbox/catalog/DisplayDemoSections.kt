package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.CountdownBlocks
import com.carai.app.uikit.components.CountdownText
import com.carai.app.uikit.components.DescriptionItem
import com.carai.app.uikit.components.Descriptions
import com.carai.app.uikit.components.ExpandVertically
import com.carai.app.uikit.components.ExpandableText
import com.carai.app.uikit.components.GaugeProgress
import com.carai.app.uikit.components.LoadingBars
import com.carai.app.uikit.components.LoadingDots
import com.carai.app.uikit.components.LoadingSpinner
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.Marquee
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.NoticeCarousel
import com.carai.app.uikit.components.ProgressBar
import com.carai.app.uikit.components.ProportionBar
import com.carai.app.uikit.components.ProportionPart
import com.carai.app.uikit.components.RichText
import com.carai.app.uikit.components.RingProgress
import com.carai.app.uikit.components.SegmentedProgress
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.TextClock
import com.carai.app.uikit.components.Timeline
import com.carai.app.uikit.components.TimelineItem
import com.carai.app.uikit.components.TimelineState
import com.carai.app.uikit.components.TimerText
import com.carai.app.uikit.components.Trend
import com.carai.app.uikit.components.rememberStopwatch
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun StatisticDemo() {
    var month by remember { mutableIntStateOf(0) }
    val data = listOf(Triple(1286.0, 13.2, 268.5), Triple(2043.0, 14.8, 412.0))[month]
    DemoSection("基础") {
        Row(Modifier.fillMaxWidth()) {
            Statistic("本月里程", data.first, Modifier.weight(1f), unit = "km", trend = if (month == 0) Trend("12.4%", up = true) else Trend("5.8%", up = false))
            Statistic("百公里电耗", data.second, Modifier.weight(1f), unit = "kWh", decimals = 1, trend = Trend("3.1%", up = month == 1, good = month == 0))
        }
        Tag(if (month == 0) "看上个月" else "看这个月", size = TagSize.LARGE, pill = true, onClick = { month = 1 - month })
    }
    DemoSection("并排") {
        val items = listOf("动态" to 36.0, "粉丝" to 1024.0, "获赞" to 8848.0, "积分" to null)
        StatisticRow(items.size) { i -> Statistic(items[i].first, items[i].second, size = AppFonts.title, align = Alignment.CenterHorizontally) }
    }
    DemoSection("金额") { Statistic("累计节省", data.third, prefix = "¥ ", decimals = 2, size = 32.sp, color = AppColors.brand) }
}

@Composable
internal fun ProgressDemo() {
    var p by remember { mutableFloatStateOf(0.72f) }
    val gradient = Brush.horizontalGradient(listOf(AppColors.brand.copy(alpha = 0.4f), AppColors.brand))
    DemoSection("线形") {
        ProgressBar(p, label = "${(p * 100).roundToInt()}%")
        ProgressBar(p, height = 10.dp, brush = gradient)
        ProgressBar(0.18f, color = AppColors.warning, label = "18%")
        ProgressBar(1f, color = AppColors.success, height = 4.dp, label = "完成")
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            Tag("减少", size = TagSize.LARGE, pill = true, onClick = { p = (p - 0.2f).coerceAtLeast(0f) })
            Tag("增加", size = TagSize.LARGE, pill = true, onClick = { p = (p + 0.2f).coerceAtMost(1f) })
        }
    }
    DemoSection("环形") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RingProgress(p, size = 96.dp, strokeWidth = 8.dp) { RingLabel("${(p * 100).roundToInt()}%", "电量") }
            RingProgress(p, size = 96.dp, strokeWidth = 8.dp, sweep = 270f, brush = Brush.verticalGradient(listOf(AppColors.success, AppColors.brand))) { RingLabel("438", "km") }
            RingProgress(0.4f, size = 48.dp, strokeWidth = 5.dp, color = AppColors.warning) { Text("4/10", color = AppColors.textSecondary, fontSize = AppFonts.tiny) }
        }
    }
    DemoSection("仪表盘") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GaugeProgress(p * 160, max = 160f, size = 200.dp, ticks = 8, brush = Brush.horizontalGradient(listOf(AppColors.success, AppColors.brand))) { RingLabel("${(p * 160).roundToInt()}", "km/h", 36.sp) }
        }
    }
    DemoSection("分段") {
        SegmentedProgress(2f, 5)
        SegmentedProgress(2.5f, 4, height = 6.dp, color = AppColors.success)
    }
    DemoSection("占比") {
        ProportionBar(listOf(ProportionPart("驾驶", 62f, AppColors.brand), ProportionPart("空调", 21f, AppColors.success), ProportionPart("其他", 12f, AppColors.warning)))
    }
}

@Composable
private fun RingLabel(value: String, unit: String, size: TextUnit = 20.sp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = AppColors.textPrimary, fontSize = size, fontWeight = FontWeight.Bold)
        Text(unit, color = AppColors.textSecondary, fontSize = AppFonts.tiny)
    }
}

@Composable
internal fun LoadingIndicatorDemo() {
    DemoSection("三种动效") {
        Row(Modifier.fillMaxWidth()) {
            listOf<Pair<String, @Composable () -> Unit>>("圆环" to { LoadingSpinner(size = 28.dp) }, "跳点" to { LoadingDots(dotSize = 8.dp) }, "音浪" to { LoadingBars() }).forEach { (name, view) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { view() }
                    DemoLabel(name)
                }
            }
        }
    }
    DemoSection("大小与颜色") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space6), verticalAlignment = Alignment.CenterVertically) {
            LoadingSpinner(size = 16.dp, color = AppColors.textSecondary, strokeWidth = 2.dp)
            LoadingSpinner(size = 40.dp, color = AppColors.success)
            LoadingDots(dotSize = 5.dp, color = AppColors.textSecondary)
            LoadingBars(height = 32.dp, bars = 5, color = AppColors.danger)
        }
    }
}

@Composable
internal fun DemoScope.TimeDemo() {
    val overlay = LocalOverlay.current
    val clock = graph.core.clock
    val base = remember { clock.nowMillis() }
    var end by remember { mutableStateOf(base + 10_000) }
    DemoSection("倒计时") {
        DemoRow("支付剩余") { CountdownText(base + 899_000, pattern = "mm:ss", color = AppColors.danger) }
        DemoRow("活动剩余") { CountdownBlocks(base + 2 * 86_400_000L + 5_025_000L) }
        DemoRow("距结束") { CountdownBlocks(base + 5_025_000L, color = AppColors.textPrimary.copy(alpha = 0.85f)) }
        DemoRow("带十分位") { CountdownText(base + 65_000, pattern = "mm:ss.S") }
        DemoRow("10 秒后回调") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                CountdownText(end, pattern = "s 秒") { overlay.toast("时间到") }
                Tag("重来", size = TagSize.MEDIUM, onClick = { end = clock.nowMillis() + 10_000 })
            }
        }
    }
    DemoSection("计时") {
        val watch = rememberStopwatch()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            TimerText(watch.elapsedMs, Modifier.weight(1f), pattern = "mm:ss.S", size = 28.sp)
            Tag(if (watch.running) "暂停" else "开始", size = TagSize.LARGE, pill = true, icon = if (watch.running) AppIcons.PAUSE else AppIcons.PLAY, onClick = { if (watch.running) watch.pause() else watch.start() })
            Tag("清零", size = TagSize.LARGE, pill = true, color = AppColors.textSecondary, onClick = { watch.reset() })
        }
    }
    DemoSection("时钟") {
        TextClock(pattern = "HH:mm:ss", size = 32.sp, weight = FontWeight.Bold)
        TextClock(pattern = "yyyy年M月d日 HH:mm", size = AppFonts.caption, color = AppColors.textSecondary, weight = FontWeight.Normal)
    }
}

@Composable
private fun DemoRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = AppColors.textSecondary, fontSize = AppFonts.caption)
        content()
    }
}

@Composable
internal fun NoticeDemo() {
    val overlay = LocalOverlay.current
    var show by remember { mutableStateOf(true) }
    DemoSection("单条", plain = true) {
        NoticeBar("车辆已锁好", icon = AppIcons.SUCCESS, color = AppColors.success)
        NoticeBar("放不下时自动滚动：车辆将于今晚 02:00 至 04:00 进行系统升级，请保持车辆停放并连接网络", onClick = { overlay.toast("查看详情") })
        NoticeBar("胎压偏低，请尽快检查", icon = AppIcons.ALERT, color = AppColors.danger, onClose = { show = !show })
        ExpandVertically(show) { NoticeBar("点上一条的关闭可以收起 / 展开这一条", icon = AppIcons.INFO, color = AppColors.brand) }
    }
    DemoSection("多条轮播", plain = true) {
        val notices = listOf("本周六自驾活动开始报名", "新版座舱主题上线", "充电满 100 度送 10 元优惠券")
        NoticeCarousel(notices, color = AppColors.brand, icon = AppIcons.HORN) { overlay.toast(notices[it]) }
    }
}

@Composable
internal fun TimelineDemo() {
    DemoSection("维修进度") {
        Timeline(
            listOf(
                TimelineItem("提交预约", "12-20 09:12"),
                TimelineItem("门店接车", "12-21 10:05", "接待顾问：李师傅。车辆外观无新增划痕，已拍照留档，预计需要两个小时完成全部项目。"),
                TimelineItem("正在保养", "10:40", "更换空调滤芯、检查制动系统", TimelineState.CURRENT, AppIcons.WRENCH),
                TimelineItem("质检", "", "完成后通知您", TimelineState.PENDING),
                TimelineItem("交车", state = TimelineState.PENDING),
            ),
        )
    }
}

@Composable
internal fun DescriptionsDemo() {
    val overlay = LocalOverlay.current
    DemoSection("订单信息") {
        Descriptions(
            listOf(
                DescriptionItem("订单号", "2026122300018", onCopy = { overlay.toast("已复制") }),
                DescriptionItem("下单时间", "2026-12-23 10:24"),
                DescriptionItem("收货地址", "上海市浦东新区张江高科技园区某某路 1000 号 3 号楼 502 室"),
                DescriptionItem("备注", ""),
            ),
        )
    }
    DemoSection("参数表（两列）") {
        Descriptions(
            listOf(DescriptionItem("续航里程", "602 km"), DescriptionItem("零百加速", "4.5 s"), DescriptionItem("电池容量", "82 kWh"), DescriptionItem("车身尺寸", "4,980 × 1,915 × 1,490 mm", span = 2), DescriptionItem("驱动方式", "双电机四驱")),
            columns = 2,
        )
    }
}

@Composable
internal fun RichTextDemo() {
    val overlay = LocalOverlay.current
    DemoSection("混排") {
        RichText(size = AppFonts.caption) {
            text("我已阅读并同意"); link("《用户协议》") { overlay.toast("用户协议") }; text("和"); link("《隐私政策》") { overlay.toast("隐私政策") }
        }
        RichText {
            icon(AppIcons.FIRE, AppColors.danger); text(" 热门 ", AppColors.danger, bold = true)
            text("充满电可以开 "); text("602", AppColors.brand, size = 24.sp, bold = true); text(" 公里，比上一代 "); text("540", strike = true, color = AppColors.textSecondary); text(" 更远 "); icon(AppIcons.CHARGE, AppColors.success)
        }
    }
    DemoSection("展开 / 收起") {
        ExpandableText("第一次开长途，全程八百多公里，中途只充了两次电。高速上辅助驾驶很稳，隧道里也没有掉线。服务区的充电桩基本不用排队，充到百分之八十大概半小时，正好吃个饭。到家之后算了算电费，比以前加油便宜了一大半，下次准备带上爸妈再走一趟。")
        ExpandableText("内容不够长时不显示展开。")
    }
    DemoSection("跑马灯") {
        Marquee { Text("正在播放：很长很长的歌曲名称，放不下的时候会循环滚动，方便看完整", color = AppColors.textPrimary, fontSize = AppFonts.body, maxLines = 1) }
        Marquee { Text("短文字保持静止", color = AppColors.textSecondary, fontSize = AppFonts.body, maxLines = 1) }
    }
}
