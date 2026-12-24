package com.carai.app.domain.assistant.understand

/**
 * 文本归一化，必须与训练端 `intent-model/intent_model/corpus.py` 的 normalize 完全一致：
 * 逐字映射、长度不变，所以模型标出的槽位下标可以直接切原文。
 */
internal object IntentText {
    const val MAX_LEN = 48
    private const val PUNCT = "，。！？、；：,.!?;:~…“”\"'‘’（）()【】[]《》<>-—/\\|@#￥$%&*+=^`_"

    fun normalize(text: String): String = buildString(text.length) {
        text.forEachIndexed { i, c ->
            append(
                when {
                    // 小数点两边都是数字才保留
                    c == '.' && i > 0 && i < text.lastIndex && text[i - 1].isAnyDigit() && text[i + 1].isAnyDigit() -> '.'
                    c.isWhitespace() || c in PUNCT -> '，'
                    c in 'A'..'Z' -> c.lowercaseChar()
                    c in '０'..'９' -> c - 0xFEE0
                    else -> c
                },
            )
        }
    }

    private fun Char.isAnyDigit() = this in '0'..'9' || this in '０'..'９'
}

/** 口语里的数字：`23`、`22.5`、`二十四`、`二十四度半`。认不出返回 null */
object SpokenNumber {
    private const val DIGITS = "零一二三四五六七八九"

    fun parse(text: String): Double? {
        val t = text.trim().removeSuffix("度").replace('两', '二')
        t.toDoubleOrNull()?.let { n -> return n.takeIf { it.isFinite() } }
        if (t.endsWith("半")) return parse(t.dropLast(1).removeSuffix("度"))?.plus(0.5)
        val (whole, frac) = t.split("点", limit = 2).let { it[0] to it.getOrNull(1) }
        val base = integer(whole) ?: return null
        if (frac == null) return base.toDouble()
        val decimals = frac.map { DIGITS.indexOf(it).takeIf { n -> n >= 0 } ?: return null }
        return "$base.${decimals.joinToString("")}".toDoubleOrNull()
    }

    private fun integer(t: String): Int? {
        val ten = t.indexOf('十')
        if (ten < 0) return if (t.length == 1) digit(t[0]) else null
        if (ten > 1 || t.length - ten > 2) return null
        val tens = if (ten == 0) 1 else digit(t[0]) ?: return null
        val ones = if (ten == t.lastIndex) 0 else digit(t[ten + 1]) ?: return null
        return tens * 10 + ones
    }

    private fun digit(c: Char): Int? = DIGITS.indexOf(c).takeIf { it >= 0 }
}
