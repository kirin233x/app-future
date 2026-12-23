package com.carai.app.core.qrcode

/** 条形码 Code 128：偶数位纯数字用 C 字符集（更短），其余用 B 字符集（可见 ASCII） */
object Code128 {
    private const val START_B = 104
    private const val START_C = 105
    private const val STOP = 106

    /** 返回条、空交替的宽度（第一个是条，单位 = 最细条宽）；含不支持的字符或为空时返回 null */
    fun encode(text: String): List<Int>? {
        if (text.isEmpty() || text.any { it !in ' '..'~' }) return null
        val digits = text.length % 2 == 0 && text.all { it in '0'..'9' }
        val codes = if (digits) text.chunked(2).map { it.toInt() } else text.map { it.code - 32 }
        val start = if (digits) START_C else START_B
        val checksum = codes.foldIndexed(start) { i, sum, c -> (sum + (i + 1) * c) % 103 }
        return (listOf(start) + codes + checksum + STOP).flatMap { c -> PATTERNS[c].map { it - '0' } }
    }

    private val PATTERNS = (
        "212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 221312 231212 112232 122132 122231 113222 123122 123221 " +
            "223211 221132 221231 213212 223112 312131 311222 321122 321221 312212 322112 322211 212123 212321 232121 111323 131123 131321 " +
            "112313 132113 132311 211313 231113 231311 112133 112331 132131 113123 113321 133121 313121 211331 231131 213113 213311 213131 " +
            "311123 311321 331121 312113 312311 332111 314111 221411 431111 111224 111422 121124 121421 141122 141221 112214 112412 122114 " +
            "122411 142112 142211 241211 221114 413111 241112 134111 111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 " +
            "214121 412121 111143 111341 131141 114113 114311 411113 411311 113141 114131 311141 411131 211412 211214 211232 2331112"
        ).split(' ')
}
