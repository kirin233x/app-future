package com.carai.app.ui.demo

import com.carai.app.core.i18n.StringTable
import com.carai.app.core.i18n.plural
import com.carai.app.core.theme.FontSizeMode

internal interface InfraStrings {
    val title: String
    fun fontSize(mode: FontSizeMode): String
    val fontScale: String
    val system: String
    val date: String
    val relative: String
    val count: String
    val plural: String
    fun items(n: Int): String
    val header: String
    val server: String
    val fallback: String
    val simulateOffline: String
    val network: String
    val queue: String
    val loadFeed: String
    val cache: String
    val records: String
    val report: String
    val throwInScope: String
    val recorded: String
    val crashPage: String
    val openDebug: String
}

internal val InfraTexts = StringTable<InfraStrings>(zhHans = InfraZh, en = InfraEn)

private object InfraZh : InfraStrings {
    override val title = "横切能力"
    override fun fontSize(mode: FontSizeMode) = when (mode) {
        FontSizeMode.SYSTEM -> "系统"
        FontSizeMode.SMALL -> "小"
        FontSizeMode.STANDARD -> "标准"
        FontSizeMode.LARGE -> "大"
        FontSizeMode.XLARGE -> "特大"
    }
    override val fontScale = "当前字号倍率"
    override val system = "跟随系统"
    override val date = "日期"
    override val relative = "相对时间"
    override val count = "数字"
    override val plural = "数量"
    override fun items(n: Int) = "$n 条"
    override val header = "请求语言"
    override val server = "服务端文案"
    override val fallback = "未下发，显示本地兜底"
    override val simulateOffline = "模拟断网"
    override val network = "网络类型"
    override val queue = "待提交操作"
    override val loadFeed = "加载社区首页（离线时读缓存）"
    override val cache = "缓存占用"
    override val records = "本地记录"
    override val report = "手动上报"
    override val throwInScope = "协程异常"
    override val recorded = "已记录"
    override val crashPage = "让页面崩溃（看错误页）"
    override val openDebug = "在调试面板查看"
}

private object InfraEn : InfraStrings {
    override val title = "Core services"
    override fun fontSize(mode: FontSizeMode) = when (mode) {
        FontSizeMode.SYSTEM -> "Auto"
        FontSizeMode.SMALL -> "S"
        FontSizeMode.STANDARD -> "M"
        FontSizeMode.LARGE -> "L"
        FontSizeMode.XLARGE -> "XL"
    }
    override val fontScale = "Text scale"
    override val system = "System"
    override val date = "Date"
    override val relative = "Relative time"
    override val count = "Numbers"
    override val plural = "Plurals"
    override fun items(n: Int) = plural(n, "1 item", "$n items")
    override val header = "Sent as"
    override val server = "Server text"
    override val fallback = "Not set, using fallback"
    override val simulateOffline = "Simulate offline"
    override val network = "Network"
    override val queue = "Pending changes"
    override val loadFeed = "Load feed (cached offline)"
    override val cache = "Cache"
    override val records = "Saved records"
    override val report = "Report"
    override val throwInScope = "Throw in scope"
    override val recorded = "Recorded"
    override val crashPage = "Crash this page"
    override val openDebug = "Open debug panel"
}
