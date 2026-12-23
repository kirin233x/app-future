package com.carai.app.core.i18n

import com.carai.app.core.log.Logger
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 国际化门面（`core.i18n`）：当前语言、手动切换（持久化）、跟随系统。
 *
 * - 写死在包里的文案：[StringTable]
 * - 服务端下发的文案：[remote]
 * - 日期 / 数字：[formats]
 *
 * 切换后 [language] 变化，uikit 的 AppTheme 会让整页重组，不需要重启或重开页面。
 */
class I18n(private val kv: KeyValueStore, systemLanguage: String) {
    private val log = Logger("I18n")
    private var systemTag: String = systemLanguage

    private val _selected = MutableStateFlow(AppLanguage.of(kv.getString(KEY)))
    /** 用户手动选择的语言；null = 跟随系统 */
    val selected: StateFlow<AppLanguage?> = _selected.asStateFlow()

    private val _language = MutableStateFlow(resolve())
    /** 当前生效的语言（UI 观察这个） */
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    /** 服务端下发的文案 */
    val remote = RemoteTexts(kv) { _language.value }

    /** 当前语言的日期 / 数字格式 */
    val formats: LocaleFormats get() = LocaleFormats.of(_language.value)

    /** 请求头 Accept-Language：当前语言优先，另一种兜底 */
    val acceptLanguage: String
        get() = (listOf(_language.value) + (AppLanguage.entries - _language.value))
            .mapIndexed { i, l -> if (i == 0) l.tag else "${l.tag};q=0.${(9 - i).coerceAtLeast(1)}" }
            .joinToString(",")

    init {
        AppLocale.current = _language.value
    }

    /** 切换语言；null = 跟随系统 */
    fun select(language: AppLanguage?) {
        if (language == null) kv.remove(KEY) else kv.putString(KEY, language.tag)
        _selected.value = language
        apply()
    }

    /** 系统语言变化（宿主通知，或新页面带来的 pageData）；空串忽略 */
    fun onSystemLanguageChanged(tag: String) {
        if (tag.isBlank() || tag == systemTag) return
        systemTag = tag
        apply()
    }

    private fun apply() {
        val next = resolve()
        AppLocale.current = next
        if (_language.value != next) log.i("language: ${_language.value.tag} → ${next.tag}")
        _language.value = next
    }

    private fun resolve(): AppLanguage = _selected.value ?: AppLanguage.match(systemTag)

    private companion object {
        const val KEY = "app_language"
    }
}

/**
 * 服务端下发的文案（活动标题、运营位、错误提示），与包内的 [StringTable] 分开：这里的 key 编译期无法检查，
 * 所以取值必须给本地兜底。
 * ```
 * core.i18n.remote.update(AppLanguage.EN, mapOf("promo.title" to "Hi {name}"))
 * core.i18n.remote.text("promo.title", fallback = "活动", "name" to "Tom")
 * ```
 */
class RemoteTexts(private val kv: KeyValueStore, private val language: () -> AppLanguage) {
    private var cache: Map<AppLanguage, Map<String, String>> = emptyMap()

    /** 用服务端返回的整包文案替换某种语言的内容，持久化 */
    fun update(language: AppLanguage, texts: Map<String, String>) {
        kv.putObject(key(language), texts)
        cache = cache + (language to texts)
    }

    /** 占位符写作 `{name}`；没有对应参数的占位符原样保留，便于发现问题 */
    fun text(key: String, fallback: String, vararg args: Pair<String, Any?>): String {
        val template = load(language())[key]?.takeIf { it.isNotEmpty() } ?: fallback
        return args.fold(template) { text, (name, value) -> text.replace("{$name}", value.toString()) }
    }

    private fun load(language: AppLanguage): Map<String, String> =
        cache[language] ?: kv.getObject<Map<String, String>>(key(language)).orEmpty().also { cache = cache + (language to it) }

    private fun key(language: AppLanguage) = "remote_texts_${language.tag}"
}
