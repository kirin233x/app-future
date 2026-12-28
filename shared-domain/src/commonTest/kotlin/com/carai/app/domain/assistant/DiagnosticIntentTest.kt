package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.assistant.understand.Inquiry
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 问原因、问结果的一轮只能查询：不管从哪条路进来，都不下发控车，也不留下等确认的操作 */
class DiagnosticIntentTest {
    private val corpus = listOf(
        "为什么解锁不了", "为什么我解锁不了？", "别解锁，我只想知道原因", "刚才失败了吗", "解锁失败，再查一下结果", "为什么解锁不了，帮我再试试",
        "车门怎么打不开", "解锁没反应", "刚才解锁成功了吗", "上次解锁怎么回事", "锁车失败了，再锁一次", "空调打不开，帮我打开空调", "为什么没锁上，锁车",
        "开窗失败然后锁车", "怎么还没解锁",
    )

    private fun AssistantSession.pending() = messages.value.filterIsInstance<AssistantMessage.Confirm>()
    private fun AssistantBench.assertUntouched(s: AssistantSession, said: String) {
        assertEquals(0, controls, "$said：不能控车")
        assertTrue(s.pending().isEmpty(), "$said：不能留下等确认的操作")
        assertTrue(s.messages.value.size > 2, "$said：要有回答")
    }

    @Test
    fun localTurnsOnlyQuery() = runTest {
        for (said in corpus) {
            val b = AssistantBench().apply { signIn() }
            val s = b.graph.assistantSession()
            s.send(said)
            b.assertUntouched(s, said)
            // 不能把「是的」接成执行
            s.send("是的")
            b.assertUntouched(s, "$said → 是的")
        }
    }

    /** 模型不听话，直接要求控车 */
    @Test
    fun cloudCannotActWhenAskedWhy() = runTest {
        var answered = 0
        for (tool in listOf("vehicle_unlock", "vehicle_lock", "ac_on")) for (said in corpus + corpus.map { "$it，总结一下" }) {
            val b = AssistantBench(cloud = true).apply { signIn() }
            b.llm.script += ScriptedLlm.call(tool)
            b.llm.script += ScriptedLlm.calls("vehicle_status" to "{}", tool to "{}")
            b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"card","node":{"type":"Column","children":[{"type":"Text","props":{"text":"查过了"}},{"type":"Button","props":{"label":"再解锁一次"},"action":{"tool":"$tool","args":{}}}]}}]}""")
            val s = b.graph.assistantSession()
            s.send(said)
            b.assertUntouched(s, "$said / $tool")
            val actions = s.messages.value.flatMap { it.blocks }.filterIsInstance<MessageBlock.Card>().flatMap { c -> buildList { c.node.walk { n -> n.action?.let { add(it.tool) } } } }
            assertTrue(tool !in actions, "$said：卡片里不能有操作按钮")
            assertTrue(b.llm.asked.none { "\"name\":\"$tool\"" in it.substringBefore("\"role\":\"assistant\"").substringAfter("\"tools\"", "") }, "这一轮不把控车工具给模型")
            if (b.llm.script.isEmpty() && s.messages.value.last() is AssistantMessage.Answer) answered++
        }
        // 不带「总结」的，现在由本地的诊断直接回答
        assertTrue(answered >= corpus.size, "模型要真的答完三轮，才说明上面的检查有意义：$answered")
    }

    /** 反例：不是在问原因时，模型要求解锁会走到确认卡片。没有它，上面那条全过也说明不了什么 */
    @Test
    fun cloudCommandsStillAskForConfirmation() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += ScriptedLlm.call("vehicle_unlock")
        val s = b.graph.assistantSession()
        s.send("这两段时间有什么不一样")
        assertEquals(1, b.llm.asked.size, "是模型要求的，不是本地听出来的")
        assertEquals("vehicle_unlock", s.pending().single().call.name, s.messages.value.toString() + b.llm.asked)
    }

    /** 查询结果自带的卡片里也有「锁车」按钮 */
    @Test
    fun cardsLoseTheirActionButtons() = runTest {
        val b = AssistantBench().apply { signIn() }
        val s = b.graph.assistantSession()
        fun actions(): List<String> = buildList { (s.messages.value.last() as? AssistantMessage.Card)?.node?.walk { n -> n.action?.let { add(it.tool) } } }
        s.send("看看车况")
        assertTrue(actions().isNotEmpty(), "平时有按钮")
        s.send("车况为什么没更新，看看车况")
        assertTrue(actions().all { b.graph.assistant[it]?.risk == FunctionRisk.QUERY })
    }

    /** 正在反问参数时改问原因，不能当成答案 */
    @Test
    fun questionIsNotAnAnswer() = runTest {
        val b = AssistantBench().apply { signIn() }
        val s = b.graph.assistantSession()
        s.send("屏蔽消息")
        b.writes.clear()
        s.send("为什么解锁不了")
        assertTrue(b.writes.isEmpty(), b.writes.toString())
        b.assertUntouched(s, "补参")
    }

    /** 反例：明确的命令照常走高风险确认；解释完再说一次也一样 */
    @Test
    fun plainCommandsStillWork() = runTest {
        val b = AssistantBench().apply { signIn() }
        val s = b.graph.assistantSession()
        s.send("为什么解锁不了，帮我再试试")
        s.send("帮我解锁")
        assertEquals("vehicle_unlock", s.pending().single().call.name)
        assertEquals(0, b.controls, "确认之前不下发")
        s.confirm(s.pending().single().id)
        assertEquals(1, b.controls)
        s.send("锁车")
        assertEquals(2, b.controls)
    }

    /** 要搜索、要发布的内容里带着「为什么」，不是在问助手 */
    @Test
    fun askingInsideContentIsNotAQuestion() {
        val local = AssistantBench().graph.assistantUnderstanding
        val run = assertIs<LocalPlan.Run>(local.understand("搜索为什么冬天续航短"))
        assertFalse(run.readOnly)
        assertEquals("为什么冬天续航短", run.calls.single().args.values.single())
    }

    @Test
    fun everydaySentencesAreNotQuestions() {
        listOf("帮我解锁", "解锁车辆", "打开空调", "热得受不了，打开空调", "锁车关空调", "空调调到24度", "别打扰我", "不用开空调了", "附近有充电站吗", "刚才忘了锁车，帮我锁车")
            .forEach { assertFalse(Inquiry.mentioned(it), it) }
        corpus.forEach { assertTrue(Inquiry.mentioned(it), it) }
    }
}
