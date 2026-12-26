package com.carai.app.ui.demo

import com.carai.app.core.i18n.plural
import com.carai.app.core.i18n.text
import com.carai.app.core.theme.FontSizeMode

internal object InfraTexts {
    val title by text(zh = "横切能力", en = "Core services")
    fun fontSize(mode: FontSizeMode): String = when (mode) {
        FontSizeMode.SYSTEM -> text(zh = "系统", en = "Auto")
        FontSizeMode.SMALL -> text(zh = "小", en = "S")
        FontSizeMode.STANDARD -> text(zh = "标准", en = "M")
        FontSizeMode.LARGE -> text(zh = "大", en = "L")
        FontSizeMode.XLARGE -> text(zh = "特大", en = "XL")
    }.value
    val fontScale by text(zh = "当前字号倍率", en = "Text scale")
    val system by text(zh = "跟随系统", en = "System")
    val date by text(zh = "日期", en = "Date")
    val relative by text(zh = "相对时间", en = "Relative time")
    val count by text(zh = "数字", en = "Numbers")
    val plural by text(zh = "数量", en = "Plurals")
    fun items(n: Int) = text(zh = "$n 条", en = plural(n, "1 item", "$n items")).value
    val header by text(zh = "请求语言", en = "Sent as")
    val server by text(zh = "服务端文案", en = "Server text")
    val fallback by text(zh = "未下发，显示本地兜底", en = "Not set, using fallback")
    val simulateOffline by text(zh = "模拟断网", en = "Simulate offline")
    val network by text(zh = "网络类型", en = "Network")
    val queue by text(zh = "待提交操作", en = "Pending changes")
    val loadFeed by text(zh = "加载社区首页（离线时读缓存）", en = "Load feed (cached offline)")
    val cache by text(zh = "缓存占用", en = "Cache")
    val records by text(zh = "本地记录", en = "Saved records")
    val report by text(zh = "手动上报", en = "Report")
    val throwInScope by text(zh = "协程异常", en = "Throw in scope")
    val recorded by text(zh = "已记录", en = "Recorded")
    val crashPage by text(zh = "让页面崩溃（看错误页）", en = "Crash this page")
    val openDebug by text(zh = "在调试面板查看", en = "Open debug panel")
}
