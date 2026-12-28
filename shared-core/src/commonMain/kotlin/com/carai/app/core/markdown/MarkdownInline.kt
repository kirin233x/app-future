package com.carai.app.core.markdown

/** 一段文字里的强调、代码、链接、图片。[partial]：末尾没写完的标记按写完了处理 */
internal class MarkdownInline(private val partial: Boolean) {
    private class Style(val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false, val link: String? = null) {
        fun with(mark: String, on: Boolean = true) = when (mark) {
            "**", "__" -> Style(on, italic, strike, link)
            "~~" -> Style(bold, italic, on, link)
            else -> Style(bold, on, strike, link)
        }
    }

    private val out = ArrayList<MdBlock>()
    private var spans = ArrayList<MdSpan>()
    private val pending = StringBuilder()
    private var allowImages = false

    fun spans(text: String): List<MdSpan> {
        read(text, Style(), 0)
        return spans
    }

    /** 段落里的图片单独成块，把段落分成前后两段 */
    fun blocks(text: String): List<MdBlock> {
        allowImages = true
        read(text, Style(), 0)
        endParagraph()
        return out
    }

    private fun endParagraph() {
        val trimmed = spans.trimmed()
        if (trimmed.isNotEmpty()) out += MdBlock.Paragraph(trimmed)
        spans = ArrayList()
    }

    private fun emit(text: String, s: Style, code: Boolean = false) {
        if (text.isEmpty()) return
        val span = MdSpan(text, s.bold, s.italic, s.strike, code, s.link)
        val last = spans.lastOrNull()
        if (last != null && last.copy(text = "") == span.copy(text = "")) spans[spans.lastIndex] = last.copy(text = last.text + text) else spans += span
    }

    private fun read(text: String, style: Style, depth: Int) {
        // 找不到结尾的标记，后面同样的也找不到，不用再找：否则一长串 ** 会越来越慢
        val unclosed = HashSet<String>()
        var i = 0
        fun flush() { emit(pending.toString(), style); pending.clear() }
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && text.getOrNull(i + 1)?.let { it in ESCAPABLE } == true -> { pending.append(text[i + 1]); i += 2 }
                c == '&' -> { val e = ENTITIES.entries.firstOrNull { text.startsWith(it.key, i) }; pending.append(e?.value ?: "&"); i += e?.key?.length ?: 1 }
                c == '`' -> {
                    val ticks = text.run(i)
                    val end = if (ticks in unclosed) -1 else text.closing(ticks, i + ticks.length)
                    if (end < 0 && !open(text, i + ticks.length)) { unclosed += ticks; pending.append(ticks); i += ticks.length } else {
                        flush()
                        emit(text.substring(i + ticks.length, if (end < 0) text.length else end).trim(), style, code = true)
                        i = if (end < 0) text.length else end + ticks.length
                    }
                }
                (c == '[' || (c == '!' && text.getOrNull(i + 1) == '[')) && style.link == null && "[" !in unclosed -> {
                    val image = c == '!'
                    val target = target(text, if (image) i + 1 else i)
                    if (target == null) { unclosed += if (partial) "" else if (text.indexOf("](", i) < 0) "[" else ""; pending.append(c); i++ } else {
                        flush()
                        when {
                            image && !target.complete -> Unit
                            image && allowImages && target.url != null -> { endParagraph(); out += MdBlock.Image(target.url, target.label) }
                            image -> emit(target.label, Style(style.bold, style.italic, style.strike, target.url))
                            depth < MAX_DEPTH -> read(target.label, Style(style.bold, style.italic, style.strike, target.url), depth + 1)
                            else -> emit(target.label, style)
                        }
                        i = target.end
                    }
                }
                c == '<' && text.startsWith("<http", i) && text.indexOf('>', i) > 0 -> {
                    val end = text.indexOf('>', i)
                    flush()
                    val url = text.substring(i + 1, end)
                    emit(url, Style(style.bold, style.italic, style.strike, safeUrl(url)))
                    i = end + 1
                }
                c == 'h' && style.link == null && (i == 0 || !text[i - 1].isAsciiWord()) && (text.startsWith("https://", i) || text.startsWith("http://", i)) -> {
                    val url = text.substring(i).takeWhile { it in '!'..'~' && it !in "<>\"`|" }.trimEnd('.', ',', ';', ':', '!', '?', ')', '*', '_', '~', '\'')
                    flush()
                    emit(url, Style(style.bold, style.italic, style.strike, safeUrl(url)))
                    i += url.length
                }
                c == '*' || c == '_' || (c == '~' && text.startsWith("~~", i)) -> {
                    val mark = if (c == '~' || text.run(i).length >= 2) "$c$c" else "$c"
                    val from = i + mark.length
                    val opens = text.getOrNull(from)?.isWhitespace() == false && (c != '_' || i == 0 || !text[i - 1].isAsciiWord())
                    val end = if (!opens || mark in unclosed || depth >= MAX_DEPTH) -1 else text.closing(mark, from)
                    val unfinished = end < 0 && depth < MAX_DEPTH && partial && (from == text.length || opens && open(text, from))
                    if (end < 0 && !unfinished) { if (opens) unclosed += mark; pending.append(mark); i = from } else {
                        flush()
                        read(text.substring(from, if (end < 0) text.length else end), style.with(mark), depth + 1)
                        i = if (end < 0) text.length else end + mark.length
                    }
                }
                else -> { pending.append(c); i++ }
            }
        }
        flush()
    }

    /** 文字还没到齐，从 [from] 到末尾都在同一行里，可以先当成写完了 */
    private fun open(text: String, from: Int) = partial && text.indexOf('\n', from) < 0

    private class Target(val label: String, val url: String?, val end: Int, val complete: Boolean = true)

    /** 从 `[` 开始的 `[文字](地址 "标题")`；不是链接时返回 null */
    private fun target(text: String, at: Int): Target? {
        var depth = 0
        var close = -1
        for (i in at until minOf(text.length, at + MAX_LABEL)) {
            if (text[i] == '\\') continue
            if (text[i] == '[') depth++ else if (text[i] == ']' && --depth == 0) { close = i; break }
        }
        if (close < 0) return if (open(text, at) && text.length - at < MAX_LABEL) Target(text.substring(at + 1), null, text.length, complete = false) else null
        val label = text.substring(at + 1, close)
        if (close == text.lastIndex && partial) return Target(label, null, text.length, complete = false)
        if (text.getOrNull(close + 1) != '(') return null
        var parens = 0
        for (i in close + 1 until minOf(text.length, close + MAX_URL)) {
            if (text[i] == '\n') return null
            if (text[i] == '(') parens++ else if (text[i] == ')' && --parens == 0) {
                val url = text.substring(close + 2, i).trim().substringBefore(' ').removeSurrounding("<", ">")
                return Target(label, safeUrl(url), i + 1)
            }
        }
        return if (open(text, close)) Target(label, null, text.length, complete = false) else null
    }

    /** 能执行脚本、读本地文件的地址直接去掉，只留文字；其余能不能打开由路由决定 */
    private fun safeUrl(url: String): String? = url.takeIf { it.length < MAX_URL && it.substringBefore(':', "").lowercase() in SCHEMES }

    private fun String.run(at: Int): String { var end = at; while (end < length && this[end] == this[at]) end++; return substring(at, end) }

    /** 和 [mark] 配对的结尾：不能紧跟在空格后面，不能在行内代码里 */
    private fun String.closing(mark: String, from: Int): Int {
        var i = from
        while (i < length) {
            val c = this[i]
            when {
                c == '\\' && mark[0] != '`' -> i += 2
                c == mark[0] -> {
                    val size = run(i).length
                    val fits = if (mark[0] == '`') size == mark.length else size == mark.length || size == 3 || (size > 3 && mark.length == 2)
                    val outside = mark[0] != '_' || getOrNull(i + size)?.isAsciiWord() != true
                    if (fits && i > from && outside && (mark[0] == '`' || !this[i - 1].isWhitespace())) return if (mark[0] == '`') i else i + size - mark.length
                    i += size
                }
                c == '`' && mark[0] != '`' -> { val ticks = run(i); val end = indexOf(ticks, i + ticks.length); i = if (end < 0) i + ticks.length else end + ticks.length }
                else -> i++
            }
        }
        return -1
    }

    private companion object {
        const val MAX_DEPTH = 6
        const val MAX_LABEL = 500
        const val MAX_URL = 2048
        const val ESCAPABLE = "\\`*_{}[]()#+-.!|~<>&:\"'"
        val SCHEMES = setOf("http", "https", "carai", "tel", "mailto")
        val ENTITIES = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&nbsp;" to " ")

        fun Char.isAsciiWord() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'

        fun List<MdSpan>.trimmed(): List<MdSpan> {
            if (isEmpty()) return this
            val l = ArrayList(this)
            l[0] = l[0].copy(text = l[0].text.trimStart())
            l[l.lastIndex] = l.last().copy(text = l.last().text.trimEnd())
            return l.filter { it.text.isNotEmpty() }
        }
    }
}
