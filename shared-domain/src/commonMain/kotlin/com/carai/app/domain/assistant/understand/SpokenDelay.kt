package com.carai.app.domain.assistant.understand

/**
 * 这句话是不是要求以后再做：「十分钟后打开空调」「每天早上七点开空调」。
 * 「我十分钟后出发，先开空调」是现在就要开，不算。宁可多问一句，不能把以后的事现在做了。
 */
object SpokenDelay {
    private const val N = "[0-9零一二两三四五六七八九十半几]+"
    /** 时间说的是用车的时刻，不是执行的时刻 */
    private const val NOT_TRIP = "(?!.{0,4}(?:出发|出门|下楼|上车|开车|用车|走|到|回))"
    private val PATTERNS = listOf(
        "(?:$N 个?(?:秒钟?|分钟|刻钟|半?小时|半?钟头|天)(?:以后|之后|后|再)|过$N 个?(?:分钟|小时)|过?一会儿?再|过会儿?|等会儿?|待会儿?|等下|稍后|晚点)$NOT_TRIP",
        "(?:每天|每晚|每早|每周|天天|明天|明早|明晚|后天|今晚)$NOT_TRIP",
        "(?:凌晨|早上|上午|中午|下午|傍晚|晚上|夜里)$N(?:点|:|：)$NOT_TRIP",
        "$N(?:点|时)(?:整|半|钟|[一三]刻|$N 分)?(?:的时候|准时|就|再|帮我|给我|把)*(?:打开|开|关|锁|解锁)",
    ).map { Regex(it.replace(" ", "")) }

    fun mentioned(text: String): Boolean = text.replace(" ", "").let { said -> PATTERNS.any { it.containsMatchIn(said) } }
}
