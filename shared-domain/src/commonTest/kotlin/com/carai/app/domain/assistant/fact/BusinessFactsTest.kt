package com.carai.app.domain.assistant.fact

import com.carai.app.core.json.asString
import com.carai.app.core.markdown.Markdown
import com.carai.app.core.time.AppClock
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.CloudAgent
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.answer.AnswerChange
import com.carai.app.domain.assistant.answer.AnswerState
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.state
import com.carai.app.domain.genui.agent.LlmClient
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A20：和车无关的业务，只写自己的 Skill 就有可信事实，助手和事实的核心一行都不用改 */
class BusinessFactsTest {
    /** 一个假想的保险业务，写法就是业务模块接入时的写法 */
    private class InsuranceSkill(private val clock: AppClock) : AssistantSkill {
        var active = true
        var claim: String? = "审核中"

        override val id = "insurance"
        override val group = SkillGroup.SHOPPING
        override val functions = listOf(
            AssistantFunction(
                name = "insurance_policy", title = "查保单", description = "查询车险保单", risk = FunctionRisk.QUERY, examples = listOf("查保单"),
                output = QueryOutput(
                    "现在的保单", "保险", validMinutes = 10,
                    number("days_left", "保险剩余天数", "天", level = { if ((it.content.toDoubleOrNull() ?: 0.0) < 30) "danger" else "normal" }),
                    state("policy", "保单", observed = "at", level = { if (it.content == "生效中") "normal" else "danger" }),
                    claims = listOf(Claim("policy", listOf("保单", "保险"), "没有?生效|失效|过期" to { it["policy"].asString() == "已失效" }, "有效|生效" to { it["policy"].asString() == "生效中" }, roots = "生效|有效|过期|失效|正常")),
                ),
            ) { AssistantReply.Text("保单", data = buildJsonObject { put("days_left", if (active) 200 else 0); put("policy", if (active) "生效中" else "已失效"); put("at", clock.nowMillis()) }) },
            AssistantFunction(
                name = "insurance_claim", title = "查理赔", description = "查询理赔进度", risk = FunctionRisk.QUERY, examples = listOf("查理赔"),
                output = QueryOutput("最近一次理赔", "保险", validMinutes = 10, state("progress", "理赔"), number("paid_yuan", "赔付金额", "元"), strict = true, claims = listOf(Claim("progress", listOf("理赔", "赔付", "赔款"), roots = "通过|到账|成功|完成|了"))),
            ) { claim?.let { AssistantReply.Text("理赔", data = buildJsonObject { put("progress", it) }) } ?: AssistantReply.Failed("没查到") },
        )
    }

    private class Bench {
        private val app = AssistantBench(cloud = true)
        val llm = app.llm
        val clock = app.clock
        val skill = InsuranceSkill(clock)
        val agent = CloudAgent(LlmClient(LlmConfig("https://llm.test", "k", "m"), app.graph.llmClient), AssistantRegistry().apply { register(skill) }, clock = clock) { true }

        suspend fun ask(vararg replies: String): List<MessageBlock> {
            llm.script += replies
            val state = AnswerState(1)
            agent.ask("我的保险怎么样", 1) { state.accept(it); if (it.change is AnswerChange.Failed) error("${it.change}") }
            return state.blocks
        }

        suspend fun say(text: String) = ask(ScriptedLlm.say(text)).text
    }

    private companion object { val List<MessageBlock>.text get() = joinToString("\n") { Markdown.plainText((it as MessageBlock.Text).markdown) } }

    @Test
    fun aNewBusinessGetsTheSameProtection() = runTest {
        val b = Bench()
        assertFalse("生效" in b.say("你的保单已经生效"), "没查过")
        assertEquals("保险到期前会提醒你续保", b.say("保险到期前会提醒你续保"))
        assertEquals("保单有效，保险剩余天数 200 天", b.ask(ScriptedLlm.call("insurance_policy"), ScriptedLlm.say("保单有效，保险剩余天数 200 天")).text)
        assertFalse("过期" in b.say("保单过期了"))
        assertFalse("20 天" in b.say("保险剩余天数 20 天"))

        b.skill.active = false
        b.clock.advanceMillis(60_000)
        val blocks = b.ask(ScriptedLlm.call("insurance_policy"), ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"fact","ref":"insurance_policy_2.policy","presentation":"sentence"},{"id":"b","type":"card","node":{"type":"StatusBadge","props":{"level":"normal","fact":"${'$'}ref:insurance_policy_2.policy"}}},{"id":"c","type":"markdown","text":"之前是{{insurance_policy_1.policy}}，保单有效"}]}"""))
        assertEquals("当前保单已失效。", blocks.take(1).text)
        val badge = assertIs<MessageBlock.Card>(blocks[1])
        assertEquals(listOf("当前保单已失效", "danger"), listOf("text", "level").map { Binder.text(badge.node.props[it], badge.data) })
        blocks.drop(2).text.let { assertTrue("生效中（" in it && "的情况）" in it && "保单（没有核实）" in it, it) }
    }

    /** 高风险也是登记一下就行；没查到时说不能确认 */
    @Test
    fun strictIsJustADeclaration() = runTest {
        val b = Bench()
        assertEquals("当前理赔审核中。", b.ask(ScriptedLlm.call("insurance_claim"), ScriptedLlm.say("理赔通过了，赔款已经到账 3000 元。")).text)
        b.skill.claim = null
        b.ask(ScriptedLlm.call("insurance_claim"), ScriptedLlm.say("理赔通过了")).text.let { assertTrue("无法回答" in it && "通过" !in it, it) }
    }
}
