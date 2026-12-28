package com.carai.app.domain.assistant.answer

import com.carai.app.core.markdown.Markdown
import com.carai.app.core.markdown.MdBlock
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class AnswerProtocolTest {
    private val data = DataContext().with("trip1", Json.parseToJsonElement("""{"km":128.5,"note":"[点我](https://evil.test) **x**","days":[{"label":"周一","km":3}]}"""))
    private fun protocol() = AnswerProtocol(DslParser(), data)
    private fun parse(blocks: String, version: String = "1") = """{"version":$version,"blocks":[$blocks]}""".let { protocol().finish(it) }
    private fun md(id: String, text: String) = """{"id":"$id","type":"markdown","text":"$text"}"""
    private fun card(id: String) = """{"id":"$id","type":"card","node":{"type":"Gauge","props":{"label":"里程","value":"${'$'}ref:trip1.km","unit":"km"}}}"""

    @Test
    fun keepsOrderAndFillsData() {
        val b = parse(listOf(md("a", "开了 {{trip1.km}} 公里"), card("b"), md("c", "没有的 {{trip1.none}}")).joinToString(","))
        assertEquals(listOf("a", "b", "c"), b.map { it.id })
        assertEquals("开了 128.5 公里", assertIs<MessageBlock.Text>(b[0]).markdown)
        assertEquals("没有的 --", assertIs<MessageBlock.Text>(b[2]).markdown, "缺的数据不能变成 0")
    }

    /** 数据里带的链接和标记只当文字，不能变成可以点的 */
    @Test
    fun dataCannotAddMarkup() {
        val text = assertIs<MessageBlock.Text>(parse(md("a", "备注：{{trip1.note}}")).single()).markdown
        assertEquals("备注：[点我](https://evil.test) **x**", Markdown.plainText(text))
    }

    @Test
    fun oneBrokenBlockDoesNotHurtTheOthers() {
        val b = parse(listOf(md("a", "一"), """{"id":"x","type":"card","node":{"type":"Nope"}}""", """{"id":"y","type":"video"}""", """{"id":"z","type":"card"}""", "7", md("a", "二"), """{"type":"markdown","text":"三"}""").joinToString(","))
        assertEquals(listOf("一", "二", "三"), b.filterIsInstance<MessageBlock.Text>().map { it.markdown })
        assertEquals(3, b.filterIsInstance<MessageBlock.Broken>().size, "不是对象的直接跳过")
        assertEquals(b.size, b.map { it.id }.toSet().size, "重复的 id 要重新起名")
        assertTrue(b.filterIsInstance<MessageBlock.Broken>().none { "Nope" in it.reason || "{" in it.reason })
    }

    @Test
    fun unknownVersionAndLimits() {
        assertIs<MessageBlock.Broken>(parse(md("a", "一"), version = "2").single())
        assertTrue(protocol().update("""{"version":9,"blocks":[${md("a", "一")}""").blocks.isEmpty(), "生成中也不显示")
        assertEquals(1, protocol().finish("""{"blocks":[${md("a", "一")}]}""").size, "没写版本当作 1")
        val many = parse(List(40) { md("b$it", "x") }.joinToString(","))
        assertEquals(AnswerProtocol.MAX_BLOCKS, many.count { it is MessageBlock.Text })
        assertIs<MessageBlock.Broken>(many.last())
        val long = parse(md("a", "长".repeat(15_000)) + "," + md("b", "长".repeat(15_000)) + "," + card("c"))
        assertEquals(listOf(MessageBlock.Text::class, MessageBlock.Broken::class, MessageBlock.Card::class), long.map { it::class })
    }

    /** 不管从哪里断开，都不闪退、不露出 JSON；写完以后和一次收到一样 */
    @Test
    fun anyChunkingGivesTheSameResult() {
        val full = """{ "version": 1, "blocks" : [ ${md("a", "第一段 \\\"引号\\\" \\u4e2d {{trip1.km}} 和 [x] {y}\\n```\\n{\\\"a\\\":1}\\n```")} , ${card("b")}, ${md("c", "结束 \\\\")} ] , "blocks_note": ["x"] }"""
        val whole = protocol().finish(full)
        assertEquals(3, whole.size, whole.toString())
        repeat(30) { seed ->
            val r = Random(seed)
            val p = protocol()
            var i = 0
            while (i < full.length) {
                i = minOf(full.length, i + r.nextInt(1, 20))
                val now = p.update(full.substring(0, i)).blocks
                assertTrue(now.filterIsInstance<MessageBlock.Text>().none { "\"type\"" in it.markdown || "{{" in it.markdown }, now.toString())
                now.zip(whole).forEach { (a, b) -> if (a !is MessageBlock.Pending) assertEquals(b.id, a.id) }
            }
            assertEquals(whole, p.finish(full))
        }
        // 断在中间：完整的留下，没写完的说明
        val cut = protocol().finish(full.substring(0, full.indexOf("Gauge")))
        assertIs<MessageBlock.Text>(cut[0])
        assertIs<MessageBlock.Broken>(cut[1])
    }

    @Test
    fun plainJsonIsNotAnEnvelope() {
        assertTrue(AnswerProtocol.envelope("""{"version":1,"blocks":[]}"""))
        listOf("""{"type":"Column"}""", "`code`", "{", """{"version":1}""", "[1]").forEach { assertTrue(!AnswerProtocol.envelope(it), it) }
    }

    /** 旧写法返回的一句话、默认卡片照样按块显示；一句话里的符号不会被当成标记 */
    @Test
    fun oldMessagesBecomeBlocks() {
        val reply = AssistantMessage.Reply(1, "1. 用户 **a_b** 说 <b>#1</b> https://x.test/a_b")
        val text = assertIs<MessageBlock.Text>(reply.blocks.single()).markdown
        val shown = Markdown.parse(text)
        assertEquals(reply.text, Markdown.plainText(shown))
        assertEquals(1, assertIs<MdBlock.Paragraph>(shown.single()).spans.size, "没有链接和强调")
        assertTrue(AssistantMessage.Thinking(2).blocks.isEmpty())
    }
}
