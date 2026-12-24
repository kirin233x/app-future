package com.carai.app.uikit.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.StringTable
import com.carai.app.core.i18n.plural
import kotlinx.datetime.LocalDate

/** 当前语言，由 AppTheme 提供。static：切换语言时整页重组，没有直接读它的地方（日期、错误提示）也会更新 */
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.DEFAULT }

/** 取当前语言的文案：`val s = OrderTexts.current()` */
@Composable
@ReadOnlyComposable
fun <T> StringTable<T>.current(): T = of(LocalAppLanguage.current)

/** 当前语言的日期 / 数字格式：`AppFormats.current.date(time)` */
object AppFormats {
    val current: LocaleFormats @Composable @ReadOnlyComposable get() = LocaleFormats.of(LocalAppLanguage.current)
}

/**
 * uikit 组件内置文案。组件里 `UiStrings.current.cancel`；组件参数的默认值也可以这样写（默认值在 @Composable 里求值）。
 * 业务文案不要加到这里，放各自模块的 StringTable。
 */
interface UiStrings {
    // 按钮
    val ok: String
    val cancel: String
    val done: String
    val retry: String
    val refresh: String
    val delete: String
    val save: String
    val copy: String
    val close: String
    val back: String
    val more: String
    val search: String
    val clear: String
    val reset: String
    val selectAll: String
    val expand: String
    val collapse: String

    // 状态
    val loading: String
    val submitting: String
    val empty: String
    val loadFailed: String
    val loadFailedTapToRetry: String
    val noMore: String
    val pullToRefresh: String
    val releaseToRefresh: String
    val refreshing: String
    val copied: String
    val saved: String
    val comingSoon: String

    // 网络
    val offline: String
    fun offlineSince(time: String): String
    fun staleSince(time: String): String

    // 选择器、验证码
    val pickDate: String
    val pickTime: String
    val pickCity: String
    val takePhoto: String
    val chooseFromAlbum: String
    val getCode: String
    val sending: String
    fun resendIn(seconds: Int): String
    fun selectedCount(n: Int): String
    fun maxCount(n: Int): String
    fun required(field: String): String

    // 步骤、表单、日历、图表
    val next: String
    val previous: String
    val choose: String
    val enter: String
    val reload: String
    val tapToRetry: String
    val waiting: String
    val addImage: String
    val start: String
    val end: String
    val today: String
    val days: String
    val previousMonth: String
    val nextMonth: String
    val noData: String
    val noValue: String
    val total: String
    val other: String
    val signHere: String
    val noResult: String
    val noResultHint: String
    val errorHint: String
    val noNetwork: String
    val noNetworkHint: String
    val noPermission: String
    val noPermissionHint: String
    val noLocation: String
    val noLocationHint: String
    val maintenance: String
    val maintenanceHint: String
    /** 周日开头，日历表头用 */
    val weekTitles: List<String>
    fun dayCount(n: Int): String
    fun year(n: Int): String
    fun month(n: Int): String
    fun day(n: Int): String
    fun hour(n: String): String
    fun minute(n: String): String
    fun yearMonth(year: Int, month: Int): String
    fun points(count: String): String
    val qrTooLong: String
    val barcodeUnsupported: String
    fun monthDay(date: LocalDate): String

    // 链接
    val unsupportedLink: String
    val cannotOpenLink: String
    val open: String
    val openWebsite: String
    fun openWebsiteHint(host: String): String
    val leaveApp: String
    val leavePage: String
    val leave: String
    val stay: String
    fun leaveAppHint(url: String): String
    val webLoadFailed: String
    val saveToAlbum: String
    val savedToAlbum: String

    companion object {
        val table = StringTable<UiStrings>(zhHans = UiStringsZh, en = UiStringsEn)
        val current: UiStrings @Composable @ReadOnlyComposable get() = table.current()
        /** 非 @Composable 里用（OverlayController 的默认文案、点击回调）；不会触发重组 */
        val now: UiStrings get() = table.of(AppLocale.current)
    }
}

private object UiStringsZh : UiStrings {
    override val ok = "确定"
    override val cancel = "取消"
    override val done = "完成"
    override val retry = "重试"
    override val refresh = "刷新"
    override val delete = "删除"
    override val save = "保存"
    override val copy = "复制"
    override val close = "关闭"
    override val back = "返回"
    override val more = "更多"
    override val search = "搜索"
    override val clear = "清空"
    override val reset = "重置"
    override val selectAll = "全选"
    override val expand = "展开"
    override val collapse = "收起"
    override val loading = "加载中"
    override val submitting = "提交中"
    override val empty = "暂无内容"
    override val loadFailed = "加载失败"
    override val loadFailedTapToRetry = "加载失败，点击重试"
    override val noMore = "没有更多了"
    override val pullToRefresh = "下拉刷新"
    override val releaseToRefresh = "松开刷新"
    override val refreshing = "正在刷新"
    override val copied = "已复制"
    override val saved = "已保存"
    override val comingSoon = "敬请期待"
    override val offline = "当前没有网络"
    override fun offlineSince(time: String) = "当前没有网络，内容更新于$time"
    override fun staleSince(time: String) = "内容更新于$time，下拉可刷新"
    override val pickDate = "选择日期"
    override val pickTime = "选择时间"
    override val pickCity = "选择城市"
    override val takePhoto = "拍照"
    override val chooseFromAlbum = "从相册选择"
    override val getCode = "获取验证码"
    override val sending = "发送中"
    override fun resendIn(seconds: Int) = "$seconds 秒后重发"
    override fun selectedCount(n: Int) = "已选 $n 项"
    override fun maxCount(n: Int) = "最多选择 $n 项"
    override fun required(field: String) = "请填写$field"
    override val next = "下一步"
    override val previous = "上一步"
    override val choose = "请选择"
    override val enter = "请输入"
    override val reload = "重新加载"
    override val tapToRetry = "点击重试"
    override val waiting = "等待中"
    override val addImage = "添加图片"
    override val start = "开始"
    override val end = "结束"
    override val today = "今天"
    override val days = "天"
    override val previousMonth = "上个月"
    override val nextMonth = "下个月"
    override val noData = "暂无数据"
    override val noValue = "无数据"
    override val total = "合计"
    override val other = "其他"
    override val signHere = "请在此处签名"
    override val noResult = "没有找到相关内容"
    override val noResultHint = "换个关键词试试"
    override val errorHint = "出了点问题，请稍后重试"
    override val noNetwork = "网络连接失败"
    override val noNetworkHint = "请检查网络设置后重试"
    override val noPermission = "没有访问权限"
    override val noPermissionHint = "授权后即可使用该功能"
    override val noLocation = "无法获取位置"
    override val noLocationHint = "请在系统设置中开启定位服务"
    override val maintenance = "服务维护中"
    override val maintenanceHint = "我们正在升级，请稍后再来"
    override val weekTitles = listOf("日", "一", "二", "三", "四", "五", "六")
    override fun year(n: Int) = "${n}年"
    override fun month(n: Int) = "${n}月"
    override fun day(n: Int) = "${n}日"
    override fun hour(n: String) = "$n 时"
    override fun minute(n: String) = "$n 分"
    override fun yearMonth(year: Int, month: Int) = "${year}年${month}月"
    override fun points(count: String) = "${count}积分"
    override val qrTooLong = "内容过长，无法生成"
    override val barcodeUnsupported = "条形码只支持英文、数字和符号"
    override fun dayCount(n: Int) = "共 $n 天"
    override fun monthDay(date: LocalDate) = "${date.monthNumber}月${date.dayOfMonth}日 ${LocaleFormats.of(AppLanguage.ZH_HANS).weekday(date.dayOfWeek)}"
    override val unsupportedLink = "不支持的链接"
    override val cannotOpenLink = "无法打开链接"
    override val open = "打开"
    override val openWebsite = "打开外部网站？"
    override fun openWebsiteHint(host: String) = "$host\n这不是 CarAI 的网站，请不要输入账号和密码"
    override val leaveApp = "离开当前应用"
    override val leavePage = "离开这个网页？"
    override val leave = "离开"
    override val stay = "继续填写"
    override fun leaveAppHint(url: String) = "即将用其他应用打开：\n$url"
    override val webLoadFailed = "网页打不开，请检查网络后重试"
    override val saveToAlbum = "保存到相册"
    override val savedToAlbum = "已保存到相册"
}

private object UiStringsEn : UiStrings {
    override val ok = "OK"
    override val cancel = "Cancel"
    override val done = "Done"
    override val retry = "Retry"
    override val refresh = "Refresh"
    override val delete = "Delete"
    override val save = "Save"
    override val copy = "Copy"
    override val close = "Close"
    override val back = "Back"
    override val more = "More"
    override val search = "Search"
    override val clear = "Clear"
    override val reset = "Reset"
    override val selectAll = "Select all"
    override val expand = "Show more"
    override val collapse = "Show less"
    override val loading = "Loading"
    override val submitting = "Submitting"
    override val empty = "Nothing here yet"
    override val loadFailed = "Couldn't load"
    override val loadFailedTapToRetry = "Couldn't load. Tap to retry."
    override val noMore = "You've reached the end"
    override val pullToRefresh = "Pull to refresh"
    override val releaseToRefresh = "Release to refresh"
    override val refreshing = "Refreshing"
    override val copied = "Copied"
    override val saved = "Saved"
    override val comingSoon = "Coming soon"
    override val offline = "You're offline"
    override fun offlineSince(time: String) = "You're offline. Last updated $time"
    override fun staleSince(time: String) = "Last updated $time. Pull to refresh"
    override val pickDate = "Select date"
    override val pickTime = "Select time"
    override val pickCity = "Select city"
    override val takePhoto = "Take photo"
    override val chooseFromAlbum = "Choose from album"
    override val getCode = "Get code"
    override val sending = "Sending"
    override fun resendIn(seconds: Int) = "Resend in ${seconds}s"
    override fun selectedCount(n: Int) = "$n selected"
    override fun maxCount(n: Int) = "Select up to ${plural(n, "1 item", "$n items")}"
    override fun required(field: String) = "$field is required"
    override val next = "Next"
    override val previous = "Back"
    override val choose = "Select"
    override val enter = "Enter text"
    override val reload = "Reload"
    override val tapToRetry = "Tap to retry"
    override val waiting = "Waiting"
    override val addImage = "Add photo"
    override val start = "Start"
    override val end = "End"
    override val today = "Today"
    override val days = "d"
    override val previousMonth = "Previous month"
    override val nextMonth = "Next month"
    override val noData = "No data"
    override val noValue = "No data"
    override val total = "Total"
    override val other = "Other"
    override val signHere = "Sign here"
    override val noResult = "No results"
    override val noResultHint = "Try a different search"
    override val errorHint = "Something went wrong. Try again later."
    override val noNetwork = "Can't connect"
    override val noNetworkHint = "Check your connection and try again"
    override val noPermission = "You don't have access"
    override val noPermissionHint = "Allow access to use this feature"
    override val noLocation = "Can't find your location"
    override val noLocationHint = "Turn on location in system settings"
    override val maintenance = "Down for maintenance"
    override val maintenanceHint = "We're upgrading. Check back soon."
    override val weekTitles = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    override fun year(n: Int) = n.toString()
    override fun month(n: Int) = months[n - 1]
    override fun day(n: Int) = n.toString()
    override fun hour(n: String) = n
    override fun minute(n: String) = n
    override fun yearMonth(year: Int, month: Int) = "${months[month - 1]} $year"
    override fun points(count: String) = "$count pts"
    override val qrTooLong = "Too long for a QR code"
    override val barcodeUnsupported = "Only letters, numbers and symbols"
    override fun dayCount(n: Int) = plural(n, "1 day", "$n days")
    override fun monthDay(date: LocalDate) = "${LocaleFormats.of(AppLanguage.EN).weekday(date.dayOfWeek)} ${date.dayOfMonth} ${months[date.monthNumber - 1]}"
    override val unsupportedLink = "This link isn't supported"
    override val cannotOpenLink = "Couldn't open the link"
    override val open = "Open"
    override val openWebsite = "Open external site?"
    override fun openWebsiteHint(host: String) = "$host\nThis isn't a CarAI site. Don't enter your account or password"
    override val leaveApp = "Leave this app"
    override val leavePage = "Leave this page?"
    override val leave = "Leave"
    override val stay = "Stay"
    override fun leaveAppHint(url: String) = "This will open in another app:\n$url"
    override val webLoadFailed = "Couldn't load the page. Check your connection and try again"
    override val saveToAlbum = "Save to Photos"
    override val savedToAlbum = "Saved to Photos"
}
