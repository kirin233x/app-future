package com.carai.app.uikit.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.StringTable
import com.carai.app.core.i18n.plural
import com.carai.app.core.i18n.text
import kotlinx.datetime.LocalDate

/** 当前语言，由 AppTheme 提供。static：切换语言时整页重组，没有直接读它的地方（日期、错误提示）也会更新 */
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.DEFAULT }

/** 取当前语言的文案：`val s = LoginTexts.current()` */
@Composable
@ReadOnlyComposable
fun <T> StringTable<T>.current(): T = of(LocalAppLanguage.current)

/** 当前语言的日期 / 数字格式：`AppFormats.current.date(time)` */
object AppFormats {
    val current: LocaleFormats @Composable @ReadOnlyComposable get() = LocaleFormats.of(LocalAppLanguage.current)
}

/** 通用组件的内置文案。业务文案不要加到这里，放各模块的 `XxxTexts` */
object UiStrings {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    // 按钮
    val ok by text(zh = "确定", en = "OK")
    val cancel by text(zh = "取消", en = "Cancel")
    val done by text(zh = "完成", en = "Done")
    val retry by text(zh = "重试", en = "Retry")
    val refresh by text(zh = "刷新", en = "Refresh")
    val delete by text(zh = "删除", en = "Delete")
    val save by text(zh = "保存", en = "Save")
    val copy by text(zh = "复制", en = "Copy")
    val close by text(zh = "关闭", en = "Close")
    val back by text(zh = "返回", en = "Back")
    val more by text(zh = "更多", en = "More")
    val search by text(zh = "搜索", en = "Search")
    val clear by text(zh = "清空", en = "Clear")
    val reset by text(zh = "重置", en = "Reset")
    val selectAll by text(zh = "全选", en = "Select all")
    val expand by text(zh = "展开", en = "Show more")
    val collapse by text(zh = "收起", en = "Show less")

    // 状态
    val loading by text(zh = "加载中", en = "Loading")
    val submitting by text(zh = "提交中", en = "Submitting")
    val empty by text(zh = "暂无内容", en = "Nothing here yet")
    val loadFailed by text(zh = "加载失败", en = "Couldn't load")
    val loadFailedTapToRetry by text(zh = "加载失败，点击重试", en = "Couldn't load. Tap to retry.")
    val noMore by text(zh = "没有更多了", en = "You've reached the end")
    val pullToRefresh by text(zh = "下拉刷新", en = "Pull to refresh")
    val releaseToRefresh by text(zh = "松开刷新", en = "Release to refresh")
    val refreshing by text(zh = "正在刷新", en = "Refreshing")
    val copied by text(zh = "已复制", en = "Copied")
    val saved by text(zh = "已保存", en = "Saved")
    val comingSoon by text(zh = "敬请期待", en = "Coming soon")

    // 网络
    val offline by text(zh = "当前没有网络", en = "You're offline")
    fun offlineSince(time: String) = text(zh = "当前没有网络，内容更新于$time", en = "You're offline. Last updated $time").value
    fun staleSince(time: String) = text(zh = "内容更新于$time，下拉可刷新", en = "Last updated $time. Pull to refresh").value

    // 选择器、验证码
    val pickDate by text(zh = "选择日期", en = "Select date")
    val pickTime by text(zh = "选择时间", en = "Select time")
    val pickCity by text(zh = "选择城市", en = "Select city")
    val takePhoto by text(zh = "拍照", en = "Take photo")
    val chooseFromAlbum by text(zh = "从相册选择", en = "Choose from album")
    val getCode by text(zh = "获取验证码", en = "Get code")
    val sending by text(zh = "发送中", en = "Sending")
    fun resendIn(seconds: Int) = text(zh = "$seconds 秒后重发", en = "Resend in ${seconds}s").value
    fun selectedCount(n: Int) = text(zh = "已选 $n 项", en = "$n selected").value
    fun maxCount(n: Int) = text(zh = "最多选择 $n 项", en = "Select up to ${plural(n, "1 item", "$n items")}").value
    fun required(field: String) = text(zh = "请填写$field", en = "$field is required").value

    // 步骤、表单、日历、图表
    val next by text(zh = "下一步", en = "Next")
    val previous by text(zh = "上一步", en = "Back")
    val choose by text(zh = "请选择", en = "Select")
    val enter by text(zh = "请输入", en = "Enter text")
    val reload by text(zh = "重新加载", en = "Reload")
    val tapToRetry by text(zh = "点击重试", en = "Tap to retry")
    val waiting by text(zh = "等待中", en = "Waiting")
    val addImage by text(zh = "添加图片", en = "Add photo")
    val start by text(zh = "开始", en = "Start")
    val end by text(zh = "结束", en = "End")
    val today by text(zh = "今天", en = "Today")
    val days by text(zh = "天", en = "d")
    val previousMonth by text(zh = "上个月", en = "Previous month")
    val nextMonth by text(zh = "下个月", en = "Next month")
    val noData by text(zh = "暂无数据", en = "No data")
    val noValue by text(zh = "无数据", en = "No data")
    val total by text(zh = "合计", en = "Total")
    val other by text(zh = "其他", en = "Other")
    val signHere by text(zh = "请在此处签名", en = "Sign here")
    val noResult by text(zh = "没有找到相关内容", en = "No results")
    val noResultHint by text(zh = "换个关键词试试", en = "Try a different search")
    val errorHint by text(zh = "出了点问题，请稍后重试", en = "Something went wrong. Try again later.")
    val noNetwork by text(zh = "网络连接失败", en = "Can't connect")
    val noNetworkHint by text(zh = "请检查网络设置后重试", en = "Check your connection and try again")
    val noPermission by text(zh = "没有访问权限", en = "You don't have access")
    val noPermissionHint by text(zh = "授权后即可使用该功能", en = "Allow access to use this feature")
    val noLocation by text(zh = "无法获取位置", en = "Can't find your location")
    val noLocationHint by text(zh = "请在系统设置中开启定位服务", en = "Turn on location in system settings")
    val maintenance by text(zh = "服务维护中", en = "Down for maintenance")
    val maintenanceHint by text(zh = "我们正在升级，请稍后再来", en = "We're upgrading. Check back soon.")
    /** 周日开头，日历表头用 */
    val weekTitles: List<String> get() = text(zh = "日,一,二,三,四,五,六", en = "Sun,Mon,Tue,Wed,Thu,Fri,Sat").value.split(',')
    fun dayCount(n: Int) = text(zh = "共 $n 天", en = plural(n, "1 day", "$n days")).value
    fun year(n: Int) = text(zh = "${n}年", en = n.toString()).value
    fun month(n: Int) = text(zh = "${n}月", en = months[n - 1]).value
    fun day(n: Int) = text(zh = "${n}日", en = n.toString()).value
    fun hour(n: String) = text(zh = "$n 时", en = n).value
    fun minute(n: String) = text(zh = "$n 分", en = n).value
    fun yearMonth(year: Int, month: Int) = text(zh = "${year}年${month}月", en = "${months[month - 1]} $year").value
    fun points(count: String) = text(zh = "${count}积分", en = "$count pts").value
    val qrTooLong by text(zh = "内容过长，无法生成", en = "Too long for a QR code")
    val barcodeUnsupported by text(zh = "条形码只支持英文、数字和符号", en = "Only letters, numbers and symbols")
    fun monthDay(date: LocalDate) = text(zh = "${date.monthNumber}月${date.dayOfMonth}日 ${LocaleFormats.of(AppLanguage.ZH_HANS).weekday(date.dayOfWeek)}", en = "${LocaleFormats.of(AppLanguage.EN).weekday(date.dayOfWeek)} ${date.dayOfMonth} ${months[date.monthNumber - 1]}").value

    // 链接
    val unsupportedLink by text(zh = "不支持的链接", en = "This link isn't supported")
    val cannotOpenLink by text(zh = "无法打开链接", en = "Couldn't open the link")
    val open by text(zh = "打开", en = "Open")
    val openWebsite by text(zh = "打开外部网站？", en = "Open external site?")
    fun openWebsiteHint(host: String) = text(zh = "$host\n这不是 CarAI 的网站，请不要输入账号和密码", en = "$host\nThis isn't a CarAI site. Don't enter your account or password").value
    val leaveApp by text(zh = "离开当前应用", en = "Leave this app")
    val leavePage by text(zh = "离开这个网页？", en = "Leave this page?")
    val leave by text(zh = "离开", en = "Leave")
    val stay by text(zh = "继续填写", en = "Stay")
    fun leaveAppHint(url: String) = text(zh = "即将用其他应用打开：\n$url", en = "This will open in another app:\n$url").value
    val webLoadFailed by text(zh = "网页打不开，请检查网络后重试", en = "Couldn't load the page. Check your connection and try again")
    val saveToAlbum by text(zh = "保存到相册", en = "Save to Photos")
    val savedToAlbum by text(zh = "已保存到相册", en = "Saved to Photos")
}
