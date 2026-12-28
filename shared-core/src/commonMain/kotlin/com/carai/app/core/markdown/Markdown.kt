package com.carai.app.core.markdown

/** 一段样式相同的文字。[link] 不为空时可以点，**地址是不可信的**，打开前要经过路由的链接规则 */
data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

enum class MdAlign { START, CENTER, END }

/** [checked] 不为 null 表示任务列表 `- [x]` */
data class MdItem(val blocks: List<MdBlock>, val checked: Boolean? = null)

/** 界面上的一块。都是普通数据，内容一样就相等，没变的块不会重新绘制 */
sealed interface MdBlock {
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    /** [start] 是有序列表的第一个编号，无序列表为 null */
    data class Bullets(val start: Int?, val items: List<MdItem>) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Code(val language: String, val text: String) : MdBlock
    data class Table(val header: List<List<MdSpan>>, val aligns: List<MdAlign>, val rows: List<List<List<MdSpan>>>) : MdBlock
    /** 图片单独成块。[url] 不可信，能不能加载由界面层按域名决定 */
    data class Image(val url: String, val alt: String) : MdBlock
    data object Rule : MdBlock
}

/**
 * Markdown 解析，不依赖界面，见 docs/modules/markdown.md。
 * 支持标题、段落、强调、删除线、嵌套列表、任务列表、引用、行内和围栏代码、分割线、表格、链接、图片。
 * 原始 HTML 当普通文字，不解释也不执行；写错的语法按原文显示，任何输入都不抛异常。
 */
object Markdown {
    fun parse(text: String): List<MdBlock> = MarkdownStream().apply { update(text) }.finish()

    /** 去掉标记后的文字：读屏、摘要、复制用 */
    fun plainText(blocks: List<MdBlock>): String = blocks.joinToString("\n") { b ->
        when (b) {
            is MdBlock.Heading -> b.spans.plain()
            is MdBlock.Paragraph -> b.spans.plain()
            is MdBlock.Bullets -> b.items.withIndex().joinToString("\n") { (i, item) -> (b.start?.let { "${it + i}. " } ?: "• ") + plainText(item.blocks) }
            is MdBlock.Quote -> plainText(b.blocks)
            is MdBlock.Code -> b.text
            is MdBlock.Table -> (listOf(b.header) + b.rows).joinToString("\n") { row -> row.joinToString("\t") { it.plain() } }
            is MdBlock.Image -> b.alt
            MdBlock.Rule -> ""
        }
    }.trim()

    fun plainText(text: String): String = plainText(parse(text))

    /** 让 [text] 原样显示：用户、商家、服务端写的内容放进 Markdown 之前先处理，里面的链接和标记不会生效 */
    fun escape(text: String): String = buildString {
        text.lines().forEachIndexed { i, line ->
            if (i > 0) append('\n')
            // 「1. 」是列表，「1.5」不是
            val number = NUMBERED.find(line)?.range?.last
            line.forEachIndexed { c, ch ->
                val start = line.substring(0, c).isBlank()
                val web = ch == ':' && line.startsWith("://", c)
                if (ch in SPECIAL || (start && ch in LINE_START) || c == number || web) append('\\')
                append(ch)
            }
        }
    }

    private const val SPECIAL = "\\`*_[]<>|~&!"
    private const val LINE_START = "#-+"
    private val NUMBERED = Regex("^\\s*\\d+[.)](?=\\s|$)")

    private fun List<MdSpan>.plain() = joinToString("") { it.text }
}

/**
 * 边生成边解析。文字只会在末尾增加时，已经稳定的部分不再重新解析，只处理最后一段；
 * 不管分成几段到达，[finish] 的结果都和一次性 [Markdown.parse] 完全一样。
 */
class MarkdownStream {
    private var source = ""
    private val stable = ArrayList<MdBlock>()
    /** [source] 里已经变成 [stable] 的长度 */
    private var settled = 0
    /** 从哪里继续找分段的位置，前面的都看过了 */
    private var scanned = 0
    private var fence: Fence? = null
    private var blankBefore = false

    /** 解析过多少个字，性能测试用：和全文长度成正比才对，不能每来一段就重新解析一遍全文 */
    var parsedChars = 0L
        private set

    /** 到目前为止的完整文字 → 现在能显示的内容。末尾没写完的强调、代码、链接先按写完了显示，免得闪一下标记 */
    fun update(text: String): List<MdBlock> {
        val now = text.take(MAX_LENGTH)
        if (!now.startsWith(source)) reset()
        source = now
        settle()
        return stable + parse(source.substring(settled), partial = true)
    }

    fun finish(): List<MdBlock> = stable + parse(source.substring(settled), partial = false)

    private fun reset() {
        stable.clear()
        settled = 0
        scanned = 0
        fence = null
        blankBefore = false
    }

    /** 空行之后又开始了新的一段（不是列表的延续、不在代码里），前面的就不会再变 */
    private fun settle() {
        while (true) {
            val end = source.indexOf('\n', scanned)
            val line = if (end < 0) source.substring(scanned) else source.substring(scanned, end)
            val open = fence
            if (blankBefore && open == null && line.isNotEmpty() && !line[0].isWhitespace()) {
                // 「1」「-」后面还没到，可能是列表的下一项，等这一行写完
                if (end < 0 && (line[0].isDigit() || line[0] in "-*+")) return
                if (MarkdownBlocks.marker(line) == null) {
                    if (scanned > settled) stable += parse(source.substring(settled, scanned), partial = false)
                    settled = scanned
                }
                blankBefore = false
            }
            if (end < 0) return
            if (open == null) fence = Fence.open(line) else if (open.closes(line)) fence = null
            blankBefore = fence == null && line.isBlank()
            scanned = end + 1
        }
    }

    private fun parse(text: String, partial: Boolean): List<MdBlock> {
        parsedChars += text.length
        return MarkdownBlocks(partial).parse(text.split('\n'), 0)
    }

    private companion object { const val MAX_LENGTH = 100_000 }
}

/** 围栏代码的开头：三个以上的 ` 或 ~ */
internal class Fence(private val mark: Char, private val size: Int, val indent: Int, val language: String) {
    fun closes(line: String): Boolean = line.trim().let { t -> t.length >= size && t.all { it == mark } }

    companion object {
        fun open(line: String): Fence? {
            val t = line.trimStart()
            val mark = t.firstOrNull()?.takeIf { it == '`' || it == '~' } ?: return null
            val size = t.takeWhile { it == mark }.length
            val info = t.drop(size).trim()
            return if (size < 3 || (mark == '`' && '`' in info)) null else Fence(mark, size, line.length - t.length, info.substringBefore(' ').take(20))
        }
    }
}
