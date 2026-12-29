package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.AvatarData
import com.carai.app.uikit.components.AvatarGroup
import com.carai.app.uikit.components.AvatarSize
import com.carai.app.uikit.components.AvatarStatus
import com.carai.app.uikit.components.Badge
import com.carai.app.uikit.components.BadgedBox
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.TagStyle
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.VerticalDivider
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 展示 */
internal val displayDemos = DemoGroup("展示", listOf(
    ComponentDemo("cell", "列表项", "ListItem / CellGroup", AppIcons.MENU, "分组卡片自动加分割线，图标、角标、箭头始终对齐",
        code = "CellGroup(\"通用\") {\n    ListItem(\"清除缓存\", \"128MB\", onClick = { })\n    ListItem(\"关于\", icon = AppIcons.INFO, onClick = { })\n}") { CellDemo() },
    ComponentDemo("badge", "徽标", "Badge", AppIcons.BELL, "红点、数字、文字，可挂在任意内容右上角",
        code = "BadgedBox(Formats.badge(unread)) {\n    AppIcon(AppIcons.BELL, size = AppDimens.iconL)\n}") { BadgeDemo() },
    ComponentDemo("tag", "标签", "Tag", AppIcons.COUPON, "浅底 / 实心 / 描边，三档大小，可带图标、可关闭",
        code = "Tag(\"新品\", color = AppColors.danger, style = TagStyle.SOLID)") { TagDemo() },
    ComponentDemo("avatar", "头像", "Avatar", AppIcons.USER, "图片、首字、图标占位，在线状态，头像组",
        code = "Avatar(user.avatar, user.name, AvatarSize.L, status = AvatarStatus.ONLINE)\nAvatarGroup(members, total = 128)") { AvatarDemo() },
    ComponentDemo("divider", "分割线", "Divider", AppIcons.MINUS, "横向 / 竖向、缩进、虚线、带文字",
        code = "AppDivider(indent = 16.dp)\nAppDivider(text = \"或\")\nAppDivider(dashed = true)") { DividerDemo() },
    ComponentDemo("statistic", "统计数值", "Statistic", AppIcons.CHART, "大数字 + 单位 + 趋势，数值变化时滚动",
        code = "Statistic(\"本月里程\", 1286.0, unit = \"km\", trend = Trend(\"12%\", up = true))") { StatisticDemo() },
    ComponentDemo("progress", "进度条", "Progress", AppIcons.GAUGE, "线形、环形、仪表盘、分段、占比",
        code = "ProgressBar(0.72f, label = \"72%\")\nRingProgress(0.72f, sweep = 270f) { Text(\"72%\") }\nGaugeProgress(86f, max = 160f) { … }") { ProgressDemo() },
    ComponentDemo("loading_indicator", "加载动效", "LoadingIndicator", AppIcons.LOADING, "圆环、跳点、音浪三种",
        code = "LoadingSpinner()\nLoadingDots()\nLoadingBars()") { LoadingIndicatorDemo() },
    ComponentDemo("countdown", "倒计时与时钟", "Countdown / TextClock", AppIcons.TIMER, "倒计时、秒表、实时时钟，切后台不会走慢",
        code = "CountdownText(order.expireAt, pattern = \"剩余 mm:ss\") { reload() }\nCountdownBlocks(activity.endAt)\nTextClock(pattern = \"HH:mm:ss\")") { TimeDemo() },
    ComponentDemo("price", "价格", "PriceText", AppIcons.WALLET, "大小字基线对齐，可带积分和划线价",
        code = "PriceText(129_900, originalCents = 159_900)") { PriceDemo() },
    ComponentDemo("notice_bar", "公告栏", "NoticeBar", AppIcons.NOTICE, "放不下自动滚动，多条上下轮播",
        code = "NoticeBar(\"车辆今晚 02:00 进行升级\", onClose = { })\nNoticeCarousel(notices) { index -> open(index) }") { NoticeDemo() },
    ComponentDemo("timeline", "时间线", "Timeline", AppIcons.ROUTE, "物流、维修进度，连线高度跟随内容",
        code = "Timeline(listOf(TimelineItem(\"已到店\", \"10:20\", state = TimelineState.CURRENT)))") { TimelineDemo() },
    ComponentDemo("descriptions", "描述列表", "Descriptions", AppIcons.ORDER, "订单信息、参数表，可多列、可复制",
        code = "Descriptions(listOf(DescriptionItem(\"订单号\", no, onCopy = { })))") { DescriptionsDemo() },
    ComponentDemo("data_table", "数据表", "DataTable", AppIcons.CHART, "对比几个数、列参数，列宽跟着内容，放不下横向滑动",
        code = "DataTable(listOf(\"\", \"这周\", \"上周\"), listOf(listOf(\"里程\", \"128 km\", \"140 km\")))") { DataTableDemo() },
    ComponentDemo("rich_text", "富文本", "RichText", AppIcons.TEXT, "颜色、链接、图标混排，长文展开收起，跑马灯",
        code = "RichText {\n    text(\"我已阅读并同意\")\n    link(\"《用户协议》\") { }\n}\nExpandableText(content, collapsedLines = 3)") { RichTextDemo() },
    ComponentDemo("markdown", "Markdown", "MarkdownText", AppIcons.TEXT, "标题、列表、表格、代码、链接、图片，长按选字复制，可以边生成边显示",
        code = "MarkdownText(\"本周开了 **128 公里**\")\nMarkdownText(answer, streaming = true)") { MarkdownDemo() },
))

@Composable
private fun CellDemo() {
    val overlay = LocalOverlay.current
    val tap = { overlay.toast("点击") }
    DemoSection("基础", plain = true) {
        CellGroup {
            ListItem("仅标题", onClick = tap)
            ListItem("带右侧值", "已开启", onClick = tap)
            ListItem("不可点击", "1.0.0")
            ListItem("很长的标题会自动换行到第二行，不会把右边的内容挤出屏幕之外", "右侧值", onClick = tap)
            ListItem("值太长时省略", "https://api.example.com/v1/vehicles/status", onClick = tap)
        }
    }
    DemoSection("图标、副标题与角标", plain = true) {
        CellGroup {
            ListItem("消息通知", icon = AppIcons.BELL, badge = "12", onClick = tap)
            ListItem("蓝牙钥匙", "未连接", icon = AppIcons.BLUETOOTH, badge = "", onClick = tap)
            ListItem("预约保养", icon = AppIcons.WRENCH, iconTint = AppColors.brand, subtitle = "距下次保养还有 1,280 km", onClick = tap)
            ListItem("张师傅", leading = { Avatar(null, "张师傅", status = AvatarStatus.ONLINE) }, subtitle = "已接单，预计 10 分钟到达", trailing = { Tag("呼叫", size = TagSize.LARGE, pill = true, onClick = tap) })
        }
    }
    DemoSection("禁用与危险", plain = true) {
        CellGroup(footer = "注销后数据将无法恢复") {
            ListItem("暂不可用", "需要升级", enabled = false, icon = AppIcons.LOCK, onClick = tap)
            ListItem("注销账号", danger = true, showArrow = false, icon = AppIcons.DELETE, onClick = tap)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeDemo() {
    DemoSection("单独使用") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalAlignment = Alignment.CenterVertically) {
            listOf("", "1", "12", "99+", "新", "HOT").forEach { Badge(it) }
        }
    }
    DemoSection("挂在图标上") {
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(null, "", "5", "28", "99+").forEach { BadgedBox(it) { AppIcon(AppIcons.BELL, size = AppDimens.iconL) } }
        }
    }
    DemoSection("挂在头像与色块上") {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            BadgedBox("", inset = 5.dp, outline = AppColors.cardBg) { Avatar(null, "李") }
            BadgedBox("8", inset = 5.dp, outline = AppColors.cardBg) { Avatar(DemoImages[0]) }
            BadgedBox("99+", outline = AppColors.cardBg) { Avatar(DemoImages[1], rounded = true) }
            BadgedBox("新", color = AppColors.success, outline = AppColors.cardBg) { Avatar(null, rounded = true, icon = AppIcons.CAR) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDemo() {
    val tones = listOf("品牌" to AppColors.brand, "成功" to AppColors.success, "提醒" to AppColors.warning, "危险" to AppColors.danger, "中性" to AppColors.textSecondary)
    DemoSection("样式") {
        TagStyle.entries.forEach { style ->
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) { tones.forEach { (t, c) -> Tag(t, color = c, style = style, size = TagSize.MEDIUM) } }
        }
    }
    DemoSection("大小") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalAlignment = Alignment.CenterVertically) { TagSize.entries.forEach { Tag("自驾游", size = it, icon = AppIcons.HASH) } }
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalAlignment = Alignment.CenterVertically) { TagSize.entries.forEach { Tag("限时优惠", size = it, color = AppColors.danger, style = TagStyle.SOLID, pill = true) } }
    }
    DemoSection("可关闭") {
        var tags by remember { mutableStateOf(listOf("纯电", "20 万以内", "五座", "上海", "可试驾")) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            tags.forEach { t -> key(t) { Tag(t, size = TagSize.LARGE, onClose = { tags = tags - t }) } }
            if (tags.size < 5) Tag("恢复", size = TagSize.LARGE, color = AppColors.textSecondary, icon = AppIcons.UNDO, onClick = { tags = listOf("纯电", "20 万以内", "五座", "上海", "可试驾") })
        }
    }
}

@Composable
private fun AvatarDemo() {
    DemoSection("尺寸") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalAlignment = Alignment.CenterVertically) {
            listOf(AvatarSize.S, AvatarSize.M, AvatarSize.L, AvatarSize.XL).forEach { Avatar(DemoImages[0], size = it) }
        }
    }
    DemoSection("占位：首字 / 图标 / 圆角") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
            Avatar(null, "王小明"); Avatar(null, "Lily"); Avatar(null, "陈"); Avatar(null)
            Avatar(null, rounded = true, icon = AppIcons.STORE); Avatar(DemoImages[2], rounded = true)
        }
    }
    DemoSection("状态") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalAlignment = Alignment.CenterVertically) {
            Avatar(DemoImages[3], size = AvatarSize.L, status = AvatarStatus.ONLINE)
            Avatar(null, "赵", size = AvatarSize.L, status = AvatarStatus.BUSY)
            Avatar(null, "孙", status = AvatarStatus.OFFLINE)
        }
    }
    DemoSection("头像组") {
        val people = listOf(AvatarData(DemoImages[0]), AvatarData(null, "王"), AvatarData(DemoImages[1]), AvatarData(null, "李"), AvatarData(null, "孙"))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            AvatarGroup(people, total = 47)
            Text("47 位车主已报名", color = AppColors.textSecondary, fontSize = AppFonts.caption)
        }
        AvatarGroup(people, max = 5, size = AvatarSize.M)
    }
}

@Composable
private fun DividerDemo() {
    DemoSection("横向") {
        DemoLabel("默认"); AppDivider()
        DemoLabel("缩进 32"); AppDivider(indent = 32.dp)
        DemoLabel("虚线"); AppDivider(dashed = true)
    }
    DemoSection("带文字") { AppDivider(text = "或"); AppDivider(text = "以下是历史消息", dashed = true) }
    DemoSection("竖向") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            DemoLabel("纯电"); VerticalDivider(); DemoLabel("续航 602km"); VerticalDivider(); DemoLabel("五座")
        }
    }
}

@Composable
private fun PriceDemo() {
    DemoSection("基础") { PriceText(129_900); PriceText(1_999, size = 24.sp); PriceText(9_900, size = AppFonts.body) }
    DemoSection("原价与积分") { PriceText(129_900, originalCents = 159_900, size = 22.sp); PriceText(9_900, points = 2000) }
}

@Composable
internal fun DemoLabel(text: String) = Text(text, color = AppColors.textBody, fontSize = AppFonts.caption)

/** 演示图片，和其他页面的 Mock 图一致 */
internal val DemoImages = List(6) { "https://picsum.photos/seed/display$it/600/400" }
