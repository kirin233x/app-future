package com.carai.app.core.util

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/*
 * common 代码里没有 String.format，数字格式化统一用这里的方法。
 */

/** 保留 [decimals] 位小数（四舍五入）：3.14159.format(2) == "3.14"，2.0.format(1) == "2.0" */
fun Double.format(decimals: Int): String {
    if (isNaN() || isInfinite()) return toString()
    if (decimals <= 0) return roundToLong().toString()
    val factor = 10.0.pow(decimals)
    val scaled = (abs(this) * factor).roundToLong()
    val intPart = scaled / factor.toLong()
    val frac = (scaled % factor.toLong()).toString().padStart(decimals, '0')
    val sign = if (this < 0 && scaled != 0L) "-" else ""
    return "$sign$intPart.$frac"
}

fun Float.format(decimals: Int): String = toDouble().format(decimals)

/** 千分位：1234567 → "1,234,567" */
fun Long.withThousands(separator: Char = ','): String {
    val digits = abs(this).toString()
    val sb = StringBuilder()
    digits.forEachIndexed { i, c ->
        if (i > 0 && (digits.length - i) % 3 == 0) sb.append(separator)
        sb.append(c)
    }
    return (if (this < 0) "-" else "") + sb
}

fun Int.withThousands(separator: Char = ','): String = toLong().withThousands(separator)

/** 文件大小：1536 → "1.5 KB" */
fun Long.toReadableSize(): String {
    if (this < 1024) return "$this B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = this / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return "${value.format(1)} ${units[unit]}"
}

/** 中文大数：12345 → "1.2万"，123456789 → "1.2亿" */
fun Long.toChineseShort(): String = when {
    abs(this) >= 100_000_000 -> "${(this / 100_000_000.0).format(1)}亿"
    abs(this) >= 10_000 -> "${(this / 10_000.0).format(1)}万"
    else -> toString()
}
