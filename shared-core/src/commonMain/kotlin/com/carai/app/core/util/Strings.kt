package com.carai.app.core.util

import com.carai.app.core.mask.Masker

/** 手机号脱敏：13812345678 → 138****5678（同 [Masker.phone]） */
fun String.maskPhone(): String = Masker.phone(this)

/** 保留首尾，中间替换为 *（同 [Masker.mask]） */
fun String.maskMiddle(keepStart: Int, keepEnd: Int, mask: Char = '*'): String =
    if (length <= keepStart + keepEnd) this else Masker.mask(this, keepStart, keepEnd, mask)

/** 超长截断并加省略号（按字符数） */
fun String.ellipsize(maxChars: Int, ellipsis: String = "…"): String =
    if (length <= maxChars) this else take((maxChars - ellipsis.length).coerceAtLeast(0)) + ellipsis

fun String?.orIfBlank(fallback: String): String = if (this.isNullOrBlank()) fallback else this

fun String.isDigitsOnly(): Boolean = isNotEmpty() && all { it in '0'..'9' }
