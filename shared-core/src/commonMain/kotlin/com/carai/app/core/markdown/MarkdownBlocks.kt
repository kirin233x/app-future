package com.carai.app.core.markdown

/** 把一段文字拆成块。[partial]：文字还没到齐，末尾没写完的标记先按写完了处理 */
internal class MarkdownBlocks(private val partial: Boolean) {
    fun parse(lines: List<String>, depth: Int): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        val paragraph = ArrayList<String>()
        fun flush(last: Boolean) {
            if (paragraph.isEmpty()) return
            // 行尾两个空格或反斜杠是换行；聊天里直接回车也是想换行，所以都保留
            val text = paragraph.joinToString("\n") { it.trim().removeSuffix("\\") }
            out += MarkdownInline(partial && last).blocks(text)
            paragraph.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = Fence.open(line)
            val quote = line.trimStart().startsWith(">")
            val marker = marker(line)?.takeIf { paragraph.isEmpty() || it.number == null || it.number == 1 }
            val table = if (paragraph.isEmpty()) table(lines, i) else null
            when {
                line.isBlank() -> flush(false)
                fence != null -> {
                    flush(false)
                    val end = (i + 1 until lines.size).firstOrNull { fence.closes(lines[it]) } ?: lines.size
                    out += MdBlock.Code(fence.language, lines.subList(i + 1, end).joinToString("\n") { it.dropIndent(fence.indent) }.let { if (end == lines.size) it.trimEnd('\n') else it })
                    i = end
                }
                isRule(line) -> { flush(false); out += MdBlock.Rule }
                HEADING.matchEntire(line) != null -> {
                    flush(false)
                    val (marks, text) = HEADING.matchEntire(line)!!.destructured
                    out += MdBlock.Heading(marks.length, MarkdownInline(partial && i == lines.lastIndex).spans(text.trim().trimEnd('#').trim()))
                }
                table != null -> { out += table.first; i = table.second - 1 }
                quote && depth < MAX_DEPTH -> {
                    flush(false)
                    var end = i
                    while (end < lines.size && lines[end].trimStart().startsWith(">")) end++
                    out += MdBlock.Quote(parse(lines.subList(i, end).map { it.trimStart().drop(1).removePrefix(" ") }, depth + 1))
                    i = end - 1
                }
                marker != null && depth < MAX_DEPTH -> { flush(false); i = list(lines, i, marker, depth, out) - 1 }
                else -> paragraph += line
            }
            i++
        }
        flush(true)
        return out
    }

    /** 从 [from] 开始的一个列表，返回它后面一行的下标 */
    private fun list(lines: List<String>, from: Int, first: Marker, depth: Int, out: MutableList<MdBlock>): Int {
        val items = ArrayList<MdItem>()
        var i = from
        while (i < lines.size) {
            val m = marker(lines[i])?.takeIf { it.indent < first.indent + 2 && (it.number == null) == (first.number == null) } ?: break
            val body = arrayListOf(lines[i].drop(m.content))
            i++
            while (i < lines.size) {
                val line = lines[i]
                val next = marker(line)
                when {
                    line.isBlank() -> {
                        // 空行后面缩进了的还是这一项，否则列表项到此为止
                        val after = lines.drop(i).firstOrNull { it.isNotBlank() }
                        if (after == null || after.indent() < m.indent + 2) break
                        body += ""
                    }
                    line.indent() >= m.indent + 2 -> body += line.dropIndent(m.content)
                    next != null || starts(line) || lines[i - 1].isBlank() -> break
                    // 没有缩进的续行
                    else -> body += line
                }
                i++
            }
            val task = TASK.find(body[0])
            if (task != null) body[0] = body[0].drop(task.value.length)
            items += MdItem(parse(body, depth + 1), task?.let { it.groupValues[1] != " " })
            // 同一个列表的两项之间可以隔空行
            val next = (i until lines.size).firstOrNull { lines[it].isNotBlank() } ?: break
            if (marker(lines[next]) != null) i = next else break
        }
        out += MdBlock.Bullets(first.number, items)
        return i
    }

    private fun starts(line: String) = Fence.open(line) != null || HEADING.matches(line) || isRule(line) || line.trimStart().startsWith(">")

    /** 表头下面一行必须是 `|---|:--:|`，列数一致；返回表格和它后面一行的下标 */
    private fun table(lines: List<String>, at: Int): Pair<MdBlock, Int>? {
        if ('|' !in lines[at]) return null
        val rule = lines.getOrNull(at + 1) ?: return null
        if (rule.any { it !in " \t|:-" }) return null
        val header = cells(lines[at])
        val marks = cells(rule)
        if (marks.any { m -> m.removePrefix(":").removeSuffix(":").let { it.isEmpty() || it.any { c -> c != '-' } } }) return null
        if (header.size != marks.size || header.size > MAX_COLUMNS) return null
        var end = at + 2
        while (end < lines.size && lines[end].isNotBlank() && '|' in lines[end]) end++
        fun spans(text: String, last: Boolean) = MarkdownInline(partial && last).spans(text.replace(BREAK, "\n"))
        val rows = (at + 2 until minOf(end, at + 2 + MAX_ROWS)).map { r ->
            val row = cells(lines[r])
            List(header.size) { c -> spans(row.getOrElse(c) { "" }, r == lines.lastIndex) }
        }
        val aligns = marks.map { m -> if (m.endsWith(':')) (if (m.startsWith(':')) MdAlign.CENTER else MdAlign.END) else MdAlign.START }
        return MdBlock.Table(header.map { spans(it, false) }, aligns, rows) to end
    }

    private fun cells(line: String): List<String> {
        val t = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var code = false
        t.forEachIndexed { i, c ->
            if (c == '`') code = !code
            if (c == '|' && !code && t.getOrNull(i - 1) != '\\') { out += cell.toString().trim(); cell.clear() } else cell.append(c)
        }
        return (out + cell.toString().trim()).map { it.replace("\\|", "|") }
    }

    /** 列表标记。[content] 是正文从第几个字开始 */
    class Marker(val indent: Int, val number: Int?, val content: Int)

    companion object {
        private const val MAX_DEPTH = 8
        private const val MAX_COLUMNS = 12
        private const val MAX_ROWS = 200
        private val HEADING = Regex("^ {0,3}(#{1,6})(?:\\s+(.*))?$")
        private val MARKER = Regex("^(\\s*)(?:[-*+]|(\\d{1,9})[.)])(\\s+|$)")
        private val TASK = Regex("^\\[([ xX])\\]\\s+")
        private val BREAK = Regex("<br\\s*/?>")

        /** 分割线：同一个符号至少三个。不用正则，很长的一行会让正则栈溢出 */
        private fun isRule(line: String): Boolean {
            val marks = line.filterNot { it.isWhitespace() }
            return marks.length >= 3 && marks[0] in "*-_" && marks.all { it == marks[0] } && line.indent() < 4
        }

        fun marker(line: String): Marker? {
            if (isRule(line)) return null
            val m = MARKER.find(line) ?: return null
            val spaces = m.groupValues[3].length
            return Marker(m.groupValues[1].length, m.groupValues[2].toIntOrNull(), if (spaces in 1..4) m.value.length else m.value.length - spaces + minOf(spaces, 1))
        }

        private fun String.indent() = length - trimStart().length
        private fun String.dropIndent(n: Int) = drop(minOf(n, indent()))
    }
}
