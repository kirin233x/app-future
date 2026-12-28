package com.carai.app.core.markdown

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MarkdownTest {
    private fun p(vararg spans: MdSpan) = MdBlock.Paragraph(spans.toList())
    private fun t(text: String) = MdSpan(text)
    private fun spans(text: String) = assertIs<MdBlock.Paragraph>(Markdown.parse(text).single()).spans

    private val sample = """
        # 行程总结 #
        本周开了 **128.5 公里**，比上周*少*了 ~~30~~ 12 公里，详见 [报告](https://car.example.com/r?id=1&b=(2))。
        第二行 `code *x*` 和 \*不是强调\*

        - 周一
          - 早高峰
          - 晚高峰

            晚高峰的第二段
        - [x] 周二
        - [ ] 周三

        3. 三
        4. 四

        > 引用 **粗**
        > - 引用里的列表

        ```kotlin
        val a = "|" // 不是表格

        - 不是列表
        ```

        | 日期 | 里程 | 备注 |
        |:-----|----:|:---:|
        | 周一 | 32.5 | `a|b` 多行<br>第二行 |
        | 周二 | **18** |

        ![路线图](https://img.example.com/a.png "标题")

        ---
        最后一段 https://example.com/a。
    """.trimIndent()

    @Test
    fun parsesEverySupportedSyntax() {
        val b = Markdown.parse(sample)
        assertEquals(MdBlock.Heading(1, listOf(t("行程总结"))), b[0])
        val first = assertIs<MdBlock.Paragraph>(b[1]).spans
        assertEquals(MdSpan("128.5 公里", bold = true), first[1])
        assertEquals(MdSpan("少", italic = true), first[3])
        assertEquals(MdSpan("30", strike = true), first[5])
        assertEquals(MdSpan("报告", link = "https://car.example.com/r?id=1&b=(2)"), first[7])
        assertTrue(first.any { it == MdSpan("code *x*", code = true) } && first.last().text.endsWith("*不是强调*"))
        val list = assertIs<MdBlock.Bullets>(b[2])
        assertEquals(listOf(null, true, false), list.items.map { it.checked })
        val nested = assertIs<MdBlock.Bullets>(list.items[0].blocks[1])
        assertEquals(listOf(p(t("晚高峰")), p(t("晚高峰的第二段"))), nested.items[1].blocks)
        assertEquals(3, assertIs<MdBlock.Bullets>(b[3]).start)
        assertIs<MdBlock.Bullets>(assertIs<MdBlock.Quote>(b[4]).blocks[1])
        assertEquals(MdBlock.Code("kotlin", "val a = \"|\" // 不是表格\n\n- 不是列表"), b[5])
        val table = assertIs<MdBlock.Table>(b[6])
        assertEquals(listOf(MdAlign.START, MdAlign.END, MdAlign.CENTER), table.aligns)
        assertEquals(listOf(MdSpan("a|b", code = true), t(" 多行\n第二行")), table.rows[0][2])
        assertEquals(emptyList(), table.rows[1][2], "缺的格子是空的")
        assertEquals(MdBlock.Image("https://img.example.com/a.png", "路线图"), b[7])
        assertEquals(MdBlock.Rule, b[8])
        assertEquals(p(t("最后一段 "), MdSpan("https://example.com/a", link = "https://example.com/a"), t("。")), b[9])
        assertEquals(10, b.size)
    }

    /** 不管怎么分段到达，最后都和一次性解析一样；中间每一步都不能出错 */
    @Test
    fun streamingEqualsParsingAtOnce() {
        val texts = listOf(sample, "$sample\n\n$sample", "```\n没有结尾", "1. a\n\n2. b\n\n- c\n\nd\n\n   e", "- a\n\nb\n- c", "**a\n\nb**", "| a |\n\n|-|\n| b |", "~~~\n```\n\nx\n~~~\n\ny")
        for (text in texts) {
            val whole = Markdown.parse(text)
            (listOf(1, 2, 3, 7, 50).map { size -> text.chunked(size) } + List(20) { seed -> Random(seed).let { r -> buildList { var i = 0; while (i < text.length) { val n = r.nextInt(1, 40); add(text.substring(i, minOf(text.length, i + n))); i += n } } } }).forEach { chunks ->
                val stream = MarkdownStream()
                var got = ""
                chunks.forEach { got += it; stream.update(got) }
                assertEquals(whole, stream.finish(), "分成 ${chunks.size} 段：$text")
            }
        }
    }

    /** 前面的段落稳定后不再重新解析，否则一万字的回答越到后面越卡 */
    @Test
    fun settledPartsAreNotParsedAgain() {
        val text = List(200) { "第 $it 段，**重点**和 `代码`，一共四五十个字左右，用来模拟比较长的回答内容。" }.joinToString("\n\n")
        val stream = MarkdownStream()
        text.chunked(8).fold("") { got, c -> (got + c).also(stream::update) }
        assertTrue(stream.parsedChars < text.length * 12L, "解析了 ${stream.parsedChars} 字，全文 ${text.length} 字")
    }

    @Test
    fun unfinishedMarksDoNotFlicker() {
        fun live(text: String) = assertIs<MdBlock.Paragraph>(MarkdownStream().update(text).single()).spans
        assertEquals(listOf(t("开了 "), MdSpan("12", bold = true)), live("开了 **12"))
        assertEquals(listOf(t("用 "), MdSpan("abc", code = true)), live("用 `abc"))
        listOf("看[报告", "看[报告]", "看[报告](https://a.c").forEach { assertEquals("看报告", live(it).joinToString("") { s -> s.text }, it) }
        assertEquals(listOf(t("开了 **12")), spans("开了 **12"), "写完了还没有结尾，就是原文")
    }

    @Test
    fun plainTextThatLooksLikeMarkup() {
        listOf("2 * 3 * 4", "a_b_c", "{\"type\":\"Column\"}", "<script>alert(1)</script>", "5 < 6 & 7 > 3", "#话题", "1.5 公里", "[没有链接]", "a ** b").forEach {
            assertEquals(listOf(t(it)), spans(it))
        }
    }

    /** 能执行脚本、读本地文件的地址只留文字 */
    @Test
    fun dangerousLinksLoseTheirTarget() {
        listOf("javascript:alert(1)", "file:///etc/passwd", "data:text/html,x", "intent://x", "content://x", "JAVASCRIPT:x").forEach { url ->
            assertEquals(listOf(t("点我")), spans("[点我]($url)"), url)
            assertTrue(Markdown.parse("![图]($url)").none { it is MdBlock.Image }, url)
        }
        assertEquals("tel:10086", spans("[电话](tel:10086)").single().link)
    }

    @Test
    fun emphasisCombines() {
        assertEquals(listOf(MdSpan("又粗又斜", bold = true, italic = true)), spans("***又粗又斜***"))
        assertEquals(listOf(MdSpan("粗", bold = true), MdSpan("斜", bold = true, italic = true), MdSpan("粗", bold = true)), spans("**粗*斜*粗**"))
        assertEquals(listOf(MdSpan("粗", bold = true), t("，后面")), spans("**粗**，后面"))
    }

    /** 恶意或损坏的内容：不闪退、不会越来越慢 */
    @Test
    fun survivesHostileInput() {
        listOf("*", "**", "`", "[", "![", "[](", "> ", "- ", "|", "~~", "_", "\\", "#", "1. ", "<", "&").forEach { Markdown.parse(it.repeat(20_000)) }
        Markdown.parse((0..500).joinToString("\n") { " ".repeat(it * 2) + "- x" })
        val random = Random(1)
        repeat(500) { Markdown.parse(List(60) { "*_`[]()!#>-|~\\\n 1.a中<&".random(random) }.joinToString("")) }
    }

    @Test
    fun plainTextForReading() {
        assertEquals("标题\n• 一\n2 项\n• 图", Markdown.plainText("# 标题\n- 一\n\n  **2 项**\n- ![图](https://a.b/c.png)"))
    }
}
