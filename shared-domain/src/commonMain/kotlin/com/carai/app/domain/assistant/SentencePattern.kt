package com.carai.app.domain.assistant

/** 固定句式，写法见 [AssistantFunction] 的 patterns。参数以外的部分只能是文字和数字 */
internal class SentencePattern(template: String) {
    val params: List<String> = SLOT.findAll(template).map { it.groupValues[1] }.toList()
    private val regex: Regex

    init {
        require(params.isNotEmpty()) { "句式里没有参数，直接写在 examples 里：$template" }
        require(template.replace(SLOT, "").all { it.isLetterOrDigit() }) { "句式里不能有标点和空格：$template" }
        regex = Regex(template.replace(SLOT) { if (it.groupValues[2].isEmpty()) "(.+)" else " *($NUMBER) *" }, RegexOption.IGNORE_CASE)
    }

    /** 整句符合时返回各参数的值 */
    fun match(text: String): Map<String, String>? {
        val m = regex.matchEntire(text) ?: return null
        val values = m.groupValues.drop(1).map { it.trim() }
        return if (values.any { it.isEmpty() }) null else params.zip(values).toMap()
    }

    private companion object {
        val SLOT = Regex("\\{([a-z_]+)(:number)?\\}")
        const val NUMBER = "(?:百分之)?[0-9.零一二两三四五六七八九十百点]+ ?[%％]?"
    }
}
