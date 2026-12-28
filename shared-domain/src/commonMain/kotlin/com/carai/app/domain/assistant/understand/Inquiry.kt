package com.carai.app.domain.assistant.understand

/**
 * 这句话是不是在问原因或结果：「为什么解锁不了」「刚才失败了吗」「别解锁，我只想知道原因」。
 * 是的话这一轮只查询，不执行任何操作；「为什么解锁不了，帮我再试试」也先解释，重试要用户另外说。
 * 宁可多解释一句，不能在用户追问的时候又控一次车。
 */
object Inquiry {
    private const val WHAT = "(?:解锁|开锁|上锁|锁车|打开|关闭|启动|控制|执行|操作|[开关锁打解连])"
    private val PATTERNS = listOf(
        "为什么|为啥|为何|干嘛不|[怎咋]么?回事|(?:什么|啥)原因|(?:知道|查|看|问|说|告诉我)(?:一下|下)?原因|哪里?出了?(?:问题|错)",
        "[怎咋]么(?:还|又|就|都|总是?|老是?|一直)?(?:没|不|打不|解不|开不|关不|锁不)",
        "失败|[没不](?:有)?(?:成功|反应|生效)|成功了?(?:吗|没|没有|了没)",
        "$WHAT(?:车门|车窗|空调|后备箱|车)?不(?:了|开|上|掉|动|成功)",
        "(?:刚才|刚刚|上次|上一次|之前).{0,12}(?:吗|没有?|了没|什么情况)$",
    ).map(::Regex)

    fun mentioned(text: String): Boolean = text.filter { it.isLetterOrDigit() }.let { said -> PATTERNS.any { it.containsMatchIn(said) } }
}
