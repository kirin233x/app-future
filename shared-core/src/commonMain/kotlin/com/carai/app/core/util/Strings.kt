package com.carai.app.core.util

/** 手机号脱敏：13812345678 → 138****5678；长度不足 7 位时整体脱敏 */
fun String.maskPhone(): String = if (length >= 7) maskMiddle(3, 4) else "*".repeat(length)

/** 保留首尾，中间替换为 * */
fun String.maskMiddle(keepStart: Int, keepEnd: Int, mask: Char = '*'): String {
    if (length <= keepStart + keepEnd) return this
    return take(keepStart) + mask.toString().repeat(length - keepStart - keepEnd) + takeLast(keepEnd)
}

/** 超长截断并加省略号（按字符数） */
fun String.ellipsize(maxChars: Int, ellipsis: String = "…"): String =
    if (length <= maxChars) this else take((maxChars - ellipsis.length).coerceAtLeast(0)) + ellipsis

fun String?.orIfBlank(fallback: String): String = if (this.isNullOrBlank()) fallback else this

fun String.isDigitsOnly(): Boolean = isNotEmpty() && all { it in '0'..'9' }
