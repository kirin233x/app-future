package com.carai.app.core.i18n

import kotlin.concurrent.Volatile

/**
 * App 支持的语言。加一种语言 = 在这里加一项，然后按编译错误把每张 [StringTable] 的译文补齐（漏翻译编译不过）。
 *
 * @param tag BCP-47 标签，网络请求的 Accept-Language 与服务端文案按它区分
 * @param nativeName 用该语言自己的写法显示，语言选择列表里不翻译
 */
enum class AppLanguage(val tag: String, val nativeName: String) {
    ZH_HANS("zh-Hans", "简体中文"),
    EN("en", "English"),
    ;

    companion object {
        val DEFAULT = ZH_HANS

        fun of(tag: String?): AppLanguage? = entries.firstOrNull { it.tag == tag }

        /**
         * 系统语言 → App 语言。各端写法不同（`zh-Hans-CN` / `zh_CN` / `en-US`），只比较主语言；
         * 中文（含繁体）用简体，其余不支持的语言用英文。没读到系统语言时用 [DEFAULT]。
         */
        fun match(systemTag: String?): AppLanguage {
            val lang = systemTag?.trim()?.lowercase()?.replace('_', '-')?.substringBefore('-').orEmpty()
            return when (lang) {
                "" -> DEFAULT
                "zh", "yue" -> ZH_HANS
                else -> EN
            }
        }
    }
}

/**
 * 进程当前语言。页面用 `LocalAppLanguage`（会触发重组）；这里给拿不到上下文的底层代码用
 * （`AppError.userMessage`、`DateTimes.relative` 的默认参数），只由 [I18n] 写入。
 */
object AppLocale {
    @Volatile
    var current: AppLanguage = AppLanguage.DEFAULT
        internal set
}

/**
 * 业务文案的写法：中文和译文写在一起，`Text(tr("共 $n 件", "$n items"))`。页面、点击回调、ViewModel、校验提示里都能直接用。
 *
 * 语言在**调用时**决定，所以不要把结果存进会一直留着的地方（顶层 / object 的 `val`、枚举构造参数、`remember`），
 * 否则切换语言后还是旧的。枚举这样写：
 * ```
 * enum class Status(private val zh: String, private val en: String) {
 *     PAID("待发货", "Paid"); val title: String get() = tr(zh, en)
 * }
 * ```
 */
fun tr(zh: String, en: String): String = when (AppLocale.current) {
    AppLanguage.ZH_HANS -> zh
    AppLanguage.EN -> en
}

/**
 * 一组文案的全部语言版本。文案用「接口 + 每种语言一个实现」定义，缺一条译文、少一种语言都编译不过：
 * ```
 * interface OrderStrings { val title: String; fun total(n: Int): String }
 * private object OrderZh : OrderStrings { override val title = "订单"; override fun total(n: Int) = "共 $n 件" }
 * private object OrderEn : OrderStrings { override val title = "Orders"; override fun total(n: Int) = plural(n, "1 item", "$n items") }
 * val OrderTexts = StringTable<OrderStrings>(zhHans = OrderZh, en = OrderEn)
 *
 * val s = OrderTexts.current()                    // 页面（uikit 扩展，切换语言自动重组）
 * val s = OrderTexts.of(core.i18n.language.value) // 其它地方
 * ```
 */
class StringTable<T>(private val zhHans: T, private val en: T) {
    fun of(language: AppLanguage): T = when (language) {
        AppLanguage.ZH_HANS -> zhHans
        AppLanguage.EN -> en
    }
}

/** 英文复数：`plural(n, "1 item", "$n items")`。中文没有复数形式，直接拼数字 */
fun plural(n: Int, one: String, other: String): String = if (n == 1) one else other
fun plural(n: Long, one: String, other: String): String = if (n == 1L) one else other
