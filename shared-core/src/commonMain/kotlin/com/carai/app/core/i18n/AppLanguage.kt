package com.carai.app.core.i18n

import kotlin.concurrent.Volatile

/**
 * App 支持的语言。文案在 `shared-core/i18n/` 里，每种语言一个 JSON 文件，文件名就是 [tag]。
 *
 * 加一种语言（以日语为例）：
 * 1. 这里加 `JA("ja", "日本語")`；系统语言是日语时要自动选中，再在 [match] 里加一行
 * 2. 新建 `shared-core/i18n/ja.json`，内容照 `en.json` 翻译。没翻译的条目可以不写，会显示英文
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
 * 每种语言一整套实现，给日期 / 数字格式（[LocaleFormats]）这类各语言逻辑不同的内容用；登录页文案也还是这种写法。
 * 一般文案用 [i18n]。没有单独实现的语言用英文。
 */
class StringTable<T>(private val zhHans: T, private val en: T) {
    fun of(language: AppLanguage): T = if (language == AppLanguage.ZH_HANS) zhHans else en
}
