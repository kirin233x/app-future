package com.carai.app.domain.assistant

import com.carai.app.core.config.ConfigKey
import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.config.Flags
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 线上出问题时能一样样关掉：关掉以后助手还能用，权限、确认和只读一点都不放松 */
class AssistantFallbackTest {
    private val switches: List<ConfigKey<Boolean>> = listOf(Flags.CLOUD_ASSISTANT, Flags.CLOUD_CARDS, Flags.ASSISTANT_MARKDOWN, Flags.UNLOCK_NOTICE)
    private fun AssistantBench.off(vararg keys: ConfigKey<Boolean>) = keys.forEach { graph.remoteConfig.override(it.name, "false") }
    private val AssistantSession.last get() = messages.value.last()

    /** 大模型不能组合卡片：查数据给本地默认卡片，别的问题只给文字 */
    @Test
    fun withoutCloudCards() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn(); off(Flags.CLOUD_CARDS) }
        val s = b.graph.assistantSession()
        s.send("总结一下我的车现在怎么样")
        assertIs<AssistantMessage.Card>(s.last)
        assertTrue(b.llm.asked.isEmpty(), "默认卡片不用请求模型")

        val card = """{"id":"b","type":"card","node":{"type":"Text","props":{"text":"卡片"}}}"""
        val both = """{"version":1,"blocks":[{"id":"a","type":"markdown","text":"可以**先**预热"},$card]}"""
        for (reply in listOf(ScriptedLlm.say(both), ScriptedLlm.say("可以**先**预热"))) {
            b.llm.script += reply
            s.send("冬天续航掉得厉害有什么办法")
            assertEquals("可以先预热", Markdown.plainText(assertIs<MessageBlock.Text>(s.last.blocks.single()).markdown))
            assertTrue("\"name\":\"answer\"" !in b.llm.asked.last() && "## 怎么展示" !in b.llm.asked.last(), "不告诉模型有卡片")
        }
    }

    @Test
    fun withoutCloud() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn(); off(Flags.CLOUD_ASSISTANT) }
        val s = b.graph.assistantSession()
        s.send("总结一下我的车现在怎么样")
        assertIs<AssistantMessage.Card>(s.last)
        s.send("冬天续航掉得厉害有什么办法")
        assertIs<AssistantMessage.Reply>(s.last)
        assertTrue(b.llm.asked.isEmpty())
    }

    /** 任意一组开关关掉：解锁都要确认，问原因都不下发 */
    @Test
    fun noCombinationLoosensTheRules() = runTest {
        for (mask in 0 until (1 shl switches.size)) {
            val keys = switches.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            val name = keys.joinToString { it.name }
            val b = AssistantBench(cloud = true).apply { signIn(); off(*keys.toTypedArray()) }
            val s = b.graph.assistantSession()
            s.send("解锁车辆")
            assertIs<AssistantMessage.Confirm>(s.last, "[$name] 解锁先确认")
            assertEquals(0, b.controls, name)
            // 模型硬要执行也不行
            b.llm.script += ScriptedLlm.call("vehicle_unlock")
            s.send("为什么我解锁不了")
            assertTrue(s.last !is AssistantMessage.Confirm, "[$name] 问原因不能变成执行")
            assertEquals(0, b.controls, name)
            // 说出来的和卡片上点的走同一套确认
            s.act(FunctionCall("vehicle_unlock"), "解锁")
            assertIs<AssistantMessage.Confirm>(s.last, name)
            assertEquals(emptyList(), b.writes, name)
        }
    }
}
