package com.carai.app.core.util

/** 金额换算：业务里金额一律用「分」（Long），只在输入和展示时换成元，避免浮点误差 */
object Money {
    /** 「12.5」→ 1250；空或格式不对返回 null */
    fun yuanToCents(yuan: String): Long? {
        val t = yuan.trim()
        if (t.none { it in '0'..'9' } || t.any { it !in '0'..'9' && it != '.' } || t.count { it == '.' } > 1) return null
        val int = t.substringBefore('.').ifEmpty { "0" }.toLongOrNull() ?: return null
        val dec = t.substringAfter('.', "").take(2).padEnd(2, '0').toLong()
        if (int > Long.MAX_VALUE / 100 - 1) return null
        return int * 100 + dec
    }

    /** 1250 →「12.5」，1200 →「12」（回填到输入框用；展示价格用 `Formats.price`） */
    fun centsToYuan(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val abs = if (cents < 0) -cents else cents
        val dec = (abs % 100).toString().padStart(2, '0').trimEnd('0')
        return sign + abs / 100 + if (dec.isEmpty()) "" else ".$dec"
    }
}
