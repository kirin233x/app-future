package com.carai.app.core.i18n

/**
 * 按 id 取当前语言的文案。文案写在 `shared-core/i18n/语言.json`：
 * ```
 * // zh-Hans.json                        // en.json
 * "common_my_orders": "我的订单"            "common_my_orders": "My orders"
 * "ui_day_count": "共 {0} 天"              "ui_day_count": "{0} {0|day|days}"
 *
 * AppTopBar(i18n("common_my_orders"), topInset)
 * Text(i18n("ui_day_count", count))
 * ```
 * `{0}` 是第 0 个参数；`{0|day|days}` 是英文单复数，参数为 1 时用前面的。
 *
 * 每次调用都重新取，切换语言后页面立即更新；所以不要存进顶层 `val` 或 `remember`。
 * 当前语言没翻译时用英文；id 写错时原样显示 id，`tools/check/texts.py` 会在提交前拦下。
 */
fun i18n(id: String, vararg args: Any?): String = Strings.find(id, AppLocale.current, args)

/** 固定取中文。只给助手用：它目前只听得懂中文，不能随界面语言变 */
fun i18nZh(id: String, vararg args: Any?): String = Strings.find(id, AppLanguage.ZH_HANS, args)

/** 查找表由 JSON 在构建时生成（`shared-core/i18n.gradle.kts`），用到哪种语言才加载哪种 */
private object Strings {
    private val tables = AppLanguage.entries.associateWith { lazy { generatedStrings(it.tag) } }
    private val placeholder = Regex("\\{(\\d)(?:\\|([^|}]*)\\|([^}]*))?\\}")

    fun find(id: String, language: AppLanguage, args: Array<out Any?>): String {
        val template = table(language)[id] ?: table(AppLanguage.EN)[id] ?: return id
        if (args.isEmpty()) return template
        return placeholder.replace(template) { m ->
            val arg = args.getOrNull(m.groupValues[1].toInt()).toString()
            when {
                '|' !in m.value -> arg
                arg == "1" -> m.groupValues[2]
                else -> m.groupValues[3]
            }
        }
    }

    private fun table(language: AppLanguage): Map<String, String> = tables.getValue(language).value
}
