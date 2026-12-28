package com.carai.app.domain.assistant.understand

/**
 * 用户对回答的样子有没有要求。本地能查到数据，但不会总结、对比和换样式，
 * 所以听到这些说法时，就算本地认出了是哪个查询，有云端也交给云端组织；没有云端时照常给默认卡片。
 */
enum class Presentation {
    /** 只要一两句话：不给模型卡片，免得它又排一大块 */
    BRIEF,
    /** 要总结、对比、换样式 */
    COMPOSED;

    companion object {
        private val BRIEF_WORDS = Regex("[一1]句话|只[说讲]一?句|说一句|简单[说讲点]|简短|长话短说|纯文字|不要(?:卡片|图表?|表格)|别(?:用|放|给我)(?:卡片|图表?|表格)")
        private val COMPOSED_WORDS = Regex("总结|概括|归纳|汇总|对比|相比|比较|比一比|比起|差别|差多少|区别|有什么(?:不同|变化)|趋势|走势|表格|图表|画[个张成]?.{0,2}图|曲线|分析|建议|推荐|详细")

        fun of(text: String): Presentation? = if (BRIEF_WORDS.containsMatchIn(text)) BRIEF else if (COMPOSED_WORDS.containsMatchIn(text)) COMPOSED else null
    }
}
