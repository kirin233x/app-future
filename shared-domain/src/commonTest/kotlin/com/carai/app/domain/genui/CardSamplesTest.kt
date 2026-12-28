package com.carai.app.domain.genui

import com.carai.app.core.CoreGraph
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.answer.AnswerProtocol
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.registry.ComponentRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CardSamplesTest {
    /** 新增卡片组件要在 CardSamples 里加示例，否则在调试面板里看不到效果 */
    @Test
    fun everyComponentHasAnExample() {
        val dsl = CardSamples.all.joinToString { it.dsl }
        // 车控面板只给旧的动态界面演示用，助手的卡片里没有它
        val missing = ComponentRegistry.default().without("VehicleControlPanel").all.map { it.name }.filter { "\"type\":\"$it\"" !in dsl }
        assertEquals(emptyList(), missing, "这些组件没有示例")
    }

    @Test
    fun answerSampleShowsEveryBlock() {
        val parser = DslParser(tools = AppGraph(CoreGraph.forTest(), AppConfig()).assistant.toToolRegistry())
        val blocks = AnswerProtocol(parser, assertNotNull(CardSamples.data())).finish(CardSamples.ANSWER)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), blocks.map { it.id })
        assertEquals(emptyList(), blocks.filterIsInstance<MessageBlock.Broken>())
        assertEquals(emptyList(), blocks.filterIsInstance<MessageBlock.Text>().filter { "--" in it.markdown || "\\n" in it.markdown }, "数据都要有，换行没有写错")
    }

    @Test
    fun examplesAreValid() {
        val g = AppGraph(CoreGraph.forTest(), AppConfig())
        val parser = DslParser(g.cardComponents, g.assistant.toToolRegistry())
        val data = assertNotNull(CardSamples.data())
        (CardSamples.all + g.moduleCards.map { CardSample(it.def.name, it.example) }).forEach { s ->
            val r = parser.parse(s.dsl)
            assertNotNull(r.root, s.title)
            assertEquals(emptyList(), r.issues, s.title)
            Regex("sample\\.[a-z_]+").findAll(s.dsl).forEach { assertNotNull(data.resolve(it.value), "${s.title}：${it.value} 没有数据") }
        }
        assertNull(CardSamples.data("[1]"))
        assertNull(CardSamples.data("{"))
    }
}
