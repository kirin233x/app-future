package com.carai.app.uikit.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.StringTable
import com.carai.app.core.i18n.plural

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

    // 链接
    val unsupportedLink: String
    val cannotOpenLink: String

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
    override val unsupportedLink = "不支持的链接"
    override val cannotOpenLink = "无法打开链接"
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
    override val unsupportedLink = "This link isn't supported"
    override val cannotOpenLink = "Couldn't open the link"
}
