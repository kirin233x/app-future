package com.carai.app.core.util

import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.i18n.LocaleFormats
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 展示用格式化（统一在这里，页面里不要自己拼）。
 */
object Formats {
    /** 计数：999 → "999"，12345 → "1.2万" / "12.3K"，0 时可显示 [zero]（如 "点赞"） */
    fun count(n: Long, zero: String = "0"): String = if (n == 0L) zero else LocaleFormats.of(AppLocale.current).count(n)

    fun count(n: Int, zero: String = "0"): String = count(n.toLong(), zero)

    /** 价格（分 → 元）：1999 → "¥19.99"，2000 → "¥20"（[keepZeroCents] = false 时去掉 .00） */
    fun price(cents: Long, symbol: String = "¥", keepZeroCents: Boolean = false): String {
        val sign = if (cents < 0) "-" else ""
        val c = abs(cents)
        val yuan = c / 100
        val fen = c % 100
        val body = if (fen == 0L && !keepZeroCents) yuan.toString() else "$yuan.${fen.toString().padStart(2, '0')}"
        return "$sign$symbol$body"
    }

    /** 距离：860 → "860m"，2345 → "2.3km"，≥100km 不带小数 */
    fun distance(meters: Double): String = when {
        meters < 0 -> "--"
        meters < 1000 -> "${meters.roundToInt()}m"
        meters < 100_000 -> "${trimZero((meters / 1000).format(1))}km"
        else -> "${(meters / 1000).roundToLong()}km"
    }

    /** 文件大小：0 → "0 KB"，1_536 → "1.5 KB"，5_242_880 → "5 MB"。按 1024 进位 */
    fun fileSize(bytes: Long): String {
        var value = bytes.coerceAtLeast(0) / 1024.0
        val unit = listOf("KB", "MB", "GB").first { u -> (value < 1024 || u == "GB").also { if (!it) value /= 1024 } }
        return "${trimZero(value.format(if (value < 100) 1 else 0))} $unit"
    }

    /** 百分比：0.856 → "86%"（[decimals] 位小数） */
    fun percent(ratio: Double, decimals: Int = 0): String = "${trimZero((ratio * 100).format(decimals))}%"

    /** 温度：22.5 → "22.5°C"，22.0 → "22°C" */
    fun temperature(celsius: Double, unit: String = "°C"): String = "${trimZero(celsius.format(1))}$unit"

    /** 里程 / 续航（km）：12345.6 → "12,346km" */
    fun mileage(km: Double): String = "${km.roundToLong().withThousands()}km"

    /** 角标数字：0 及以下返回 null（不显示），超过 [max] 显示 "99+" */
    fun badge(count: Int, max: Int = 99): String? = if (count <= 0) null else if (count > max) "$max+" else count.toString()

    /** 数值：[decimals] 位小数，默认带千分位。1234567.891 → "1,234,567.89" */
    fun number(value: Double, decimals: Int = 0, thousands: Boolean = true): String {
        val text = value.format(decimals)
        if (!thousands) return text
        val sign = if (text.startsWith("-")) "-" else ""
        val body = text.removePrefix("-")
        val int = body.substringBefore('.').toLongOrNull() ?: return text
        return sign + int.withThousands() + body.substring(body.substringBefore('.').length)
    }

    /** 去掉多余的 .0：「1.0万」→「1万」，「2.50」→「2.5」 */
    fun trimZero(text: String): String {
        val num = text.takeWhile { it.isDigit() || it == '.' || it == '-' }
        if ('.' !in num) return text
        val trimmed = num.trimEnd('0').trimEnd('.')
        return trimmed + text.substring(num.length)
    }
}
