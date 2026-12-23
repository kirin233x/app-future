package com.carai.app.core.util

/** 输入过滤：放在 `onValueChange` 里，把不允许的字符去掉（长度限制仍用输入框的 maxLength） */
object InputFilters {
    fun digits(text: String): String = text.filter { it in '0'..'9' }

    /** 车牌 / VIN / 序列号：去空格并转大写 */
    fun upperNoSpace(text: String): String = text.filterNot { it.isWhitespace() }.uppercase()

    /** 小数输入：只留数字和第一个小数点，最多 [decimals] 位小数；开头的「.」补成「0.」，去掉多余的前导 0 */
    fun decimal(text: String, decimals: Int = 2): String {
        val kept = text.filter { it in '0'..'9' || it == '.' }
        val dot = kept.indexOf('.')
        val int = (if (dot < 0) kept else kept.substring(0, dot)).trimStart('0')
        val head = if (int.isEmpty() && kept.isNotEmpty()) "0" else int
        if (dot < 0 || decimals <= 0) return head
        return head + "." + kept.substring(dot + 1).filter { it != '.' }.take(decimals)
    }
}
