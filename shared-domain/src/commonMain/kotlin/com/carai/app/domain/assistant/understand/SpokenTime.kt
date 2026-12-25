package com.carai.app.domain.assistant.understand

/** 口语里的钟点 → 一天中的第几分钟：「晚上十点半」「早上7点」「22:30」。听不懂返回 null。「今晚」只说一次，不能当成每天，所以也不认 */
object SpokenTime {
    private val PATTERN = Regex("(?:从|每天从|每天)?(?:第二天|次日|明天)?(凌晨|半夜|深夜|明早|早上|早晨|早|上午|中午|下午|傍晚|每晚|晚上|晚|夜里)?([0-9零一二两三四五六七八九十]+)(?:点钟|点|时|:|：)(整|半|一刻|三刻|[0-9零一二三四五六七八九十]+分?)?")
    private const val DAY = 24 * 60
    private const val NOON = 12
    private const val DAWN = 5 * 60
    private val AFTERNOON = setOf("下午", "傍晚")

    fun parse(text: String): Int? = read(text)?.minute

    /** 每天重复的开始时间。「明天八点」只说一次，不能当成每天 */
    fun parseDaily(text: String): Int? = if (text.trim().startsWith("明")) null else parse(text)

    /**
     * 起止时间，只有一头说了上午下午时推断另一头：
     * 「下午两点到四点」「晚上十点到七点」取开始之后最先到的那个；都没说的「十点到七点」按晚上十点算。
     */
    fun range(from: String, to: String): Pair<Int, Int>? {
        if (parseDaily(from) == null) return null
        val start = read(from) ?: return null
        val end = read(to) ?: return null
        val evening = start.minute in 6 * 60 until NOON * 60 && start.minute > end.minute
        val afternoon = start.minute < 6 * 60 && end.period in AFTERNOON
        val begin = if (start.period == null && (evening || afternoon)) start.minute + NOON * 60 else start.minute
        if (start.period == null || end.period != null || end.hour !in 1..NOON) return begin to end.minute
        val candidates = listOf(end.minute, (end.minute + NOON * 60) % DAY).filter { it != begin }
        return begin to candidates.minBy { (it - begin + DAY) % DAY }
    }

    /**
     * 从现在（[now]，一天中的第几分钟）到用户说的钟点还有多少分钟，如「明早七点」「今晚十点」。
     * 没说上午下午时取最先到的；半夜里说的「明早」指的是天亮后，不是再过一天。
     */
    fun minutesUntil(text: String, now: Int): Int? {
        val said = text.trim().replace("今晚", "晚上").removePrefix("今天")
        val c = read(said) ?: return null
        val targets = if (c.period == null && c.hour in 1..NOON && !said.startsWith("明")) listOf(c.minute, c.minute + NOON * 60) else listOf(c.minute)
        val wait = targets.minOf { t -> (t - now + 2 * DAY) % DAY }.let { if (it == 0) DAY else it }
        val nextDay = said.startsWith("明") && now >= DAWN && now + wait < DAY
        return if (nextDay) wait + DAY else wait
    }

    private class Clock(val period: String?, val hour: Int, val minute: Int)

    private fun read(text: String): Clock? {
        val m = PATTERN.matchEntire(text.trim().replace(" ", "")) ?: return null
        val period = m.groupValues[1].ifEmpty { null }
        val hour = whole(m.groupValues[2])?.takeIf { it in 0..24 } ?: return null
        val minute = when (val t = m.groupValues[3]) {
            "", "整" -> 0
            "半" -> 30
            "一刻" -> 15
            "三刻" -> 45
            else -> whole(t.removeSuffix("分").trimStart('零'))?.takeIf { it in 0..59 } ?: return null
        }
        val h = when (period) {
            in AFTERNOON -> if (hour < NOON) hour + NOON else hour
            // 「晚上一点」是后半夜，「晚上十二点」是零点
            "晚上", "晚", "每晚", "夜里" -> if (hour == NOON) 24 else if (hour in 5 until NOON) hour + NOON else hour
            "中午" -> if (hour in 1..3) hour + NOON else hour
            "凌晨", "半夜", "深夜" -> if (hour == NOON) 0 else hour
            else -> hour
        }
        return Clock(period, hour, (h * 60 + minute) % DAY)
    }

    private fun whole(text: String): Int? = text.toIntOrNull() ?: SpokenNumber.parse(text)?.toInt()
}
