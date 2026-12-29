package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** 查到的数据过了有效期，就不能再当成现在的情况：不给模型、不能引用、不能计算 */
class AnswerFreshnessTest {
    private val min = 60_000L
    private suspend fun bench() = AssistantBench(cloud = true).apply { signIn() }
    private val AssistantSession.last get() = messages.value.last()
    private val AssistantSession.answer get() = assertIs<AssistantMessage.Answer>(last, last.toString())
    private val AssistantSession.text get() = assertIs<MessageBlock.Text>(answer.blocks.single()).markdown

    /** 最近一次请求里除了提示词以外的话 */
    private val AssistantBench.sent get() = (Json.parseToJsonElement(llm.asked.last()) as JsonObject).let { r -> (r["messages"] as JsonArray).drop(1).joinToString("\n") }

    private fun AssistantBench.battery(percent: Int, locked: Boolean = true) {
        val now = clock.nowMillis()
        backend.reply(
            "/status", 200,
            """{"code":0,"data":{"vin":"x","batteryPercent":$percent,"rangeKm":300.0,"odometerKm":9000.0,"locked":$locked,"tires":[{"position":"左前","kpa":251,"normal":true},{"position":"右前","kpa":253,"normal":true}],"reported":{"energy":$now,"doors":$now,"tires":$now,"mileage":$now}}}""", times = 1,
        )
    }

    private suspend fun AssistantBench.askStatus(s: AssistantSession) {
        battery(67)
        llm.script += ScriptedLlm.call("vehicle_status")
        llm.script += ScriptedLlm.say("电量 {{vehicle_status_1.battery_pct}}%，车门{{vehicle_status_1.doors}}")
        s.send("总结一下我的车现在怎么样")
        assertTrue("67" in s.text && "已上锁" in s.text, s.text)
    }

    @Test
    fun usableUntilTheDeadline() = runTest {
        for ((wait, usable) in listOf(5 * min - 1 to true, 5 * min to false, 30 * min to false)) {
            val b = bench()
            val s = b.graph.assistantSession()
            b.askStatus(s)
            b.clock.advanceMillis(wait)
            b.llm.script += ScriptedLlm.say("{{vehicle_status_1.battery_pct}}")
            s.send("只说一句")
            assertEquals(usable, "67" in s.text, "过了 $wait 毫秒：${s.text}")
            // 数据和上一个回答里的结论都不能再出现
            listOf("67", "已上锁").forEach { assertEquals(usable, it in b.sent, "过了 $wait 毫秒：$it\n${b.sent}") }
            // 屏幕上当时的回答还在
            assertTrue("67" in assertIs<MessageBlock.Text>(s.messages.value.filterIsInstance<AssistantMessage.Answer>().first().blocks.single()).markdown)
        }
    }

    /** 手机上查过的也一样 */
    @Test
    fun localResultsExpireToo() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.battery(67)
        s.send("看看车况")
        b.clock.advanceMillis(5 * min)
        b.llm.script += ScriptedLlm.say("{{vehicle_status_1.battery_pct}}")
        s.send("只说一句")
        assertEquals(Binder.MISSING, s.text)
        assertFalse("67" in b.sent, b.sent)
    }

    /** 过期以后重新查：用新的；查不到就说无法确认，不拿旧的顶上 */
    @Test
    fun expiredDataIsQueriedAgain() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.askStatus(s)
        b.clock.advanceMillis(30 * min)
        b.battery(41, locked = false)
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("{{vehicle_status_1.battery_pct}} {{vehicle_status_2.battery_pct}} {{vehicle_status_2.doors}}")
        s.send("只说一句")
        assertTrue(s.text.startsWith(Binder.MISSING) && "41" in s.text && "未上锁" in s.text, s.text)

        b.clock.advanceMillis(30 * min)
        val stop = b.backend.fail("/status")
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("{{vehicle_status_2.battery_pct}}")
        s.send("只说一句")
        stop()
        assertTrue("无法确认" in b.sent, b.sent)
        assertFalse("41" in b.sent, b.sent)
        assertEquals(Binder.MISSING, s.text)
    }

    /** 同一个工具查两次，各算各的时间 */
    @Test
    fun eachCallHasItsOwnTime() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.askStatus(s)
        b.clock.advanceMillis(3 * min)
        b.battery(41)
        s.send("看看车况")
        b.clock.advanceMillis(3 * min)
        b.llm.script += ScriptedLlm.say("{{vehicle_status_1.battery_pct}} {{vehicle_status_2.battery_pct}}")
        s.send("只说一句")
        assertTrue(s.text.startsWith(Binder.MISSING) && "41" in s.text, s.text)
    }

    /** 用过期的数算不了；之前算好的结果也跟着过期 */
    @Test
    fun calculationsExpireWithTheirInputs() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.battery(67)
        val max = "calculate" to """{"op":"max","values":"vehicle_status_1.tires[].kpa"}"""
        b.llm.script += ScriptedLlm.calls("vehicle_status" to "{}", max)
        b.llm.script += ScriptedLlm.say("{{calculate_2.value}}")
        s.send("总结一下我的车现在怎么样")
        assertTrue("253" in s.text, s.text)
        b.clock.advanceMillis(5 * min)
        b.llm.script += ScriptedLlm.calls(max)
        b.llm.script += ScriptedLlm.say("{{calculate_2.value}}")
        s.send("只说一句")
        assertEquals(Binder.MISSING, s.text)
        assertTrue("没有数据" in b.sent && "253" !in b.sent, b.sent)
    }

    /** 历史数据不过期，但说明是截至什么时候的 */
    @Test
    fun historicalDataStays() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        s.send("上周开了多少公里")
        b.clock.advanceMillis(60 * min)
        b.llm.script += ScriptedLlm.say("{{trip_summary_1.distance_km}}")
        s.send("只说一句")
        assertTrue(s.text.any { it.isDigit() }, s.text)
        assertTrue("as_of" in b.sent)
        assertTrue("截至" in b.graph.assistant["trip_summary"]!!.output!!.describe())
    }

    /** 过期以后才点「补上没显示的部分」：整条重新回答，不把旧的状态和新的拼在一起 */
    @Test
    fun retryAfterExpiryAnswersAgain() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.battery(67)
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"markdown","text":"电量 {{vehicle_status_1.battery_pct}}%"},{"id":"b","type":"nope"}]}""")
        s.send("总结一下我的车现在怎么样")
        b.clock.advanceMillis(5 * min)
        b.battery(41)
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("电量 {{vehicle_status_2.battery_pct}}%")
        s.retry(s.last.id)
        assertTrue("41" in s.text, s.text)
        assertFalse("67" in b.sent, b.sent)
    }
}
