package com.carai.app.domain.assistant.fact

import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.vehicle.ControlCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** AI-08、AI-10：几份数据都没过期时只认最新的；生成过程中过期、被替代、换了车和账号，都不能当作现在的 */
class LatestFactsTest {
    private val min = 60_000L
    private val ask = "总结一下我的车现在怎么样"

    private suspend fun bench() = AssistantBench(cloud = true).apply { signIn() }
    private val AssistantSession.answers get() = messages.value.filterIsInstance<AssistantMessage.Answer>()
    private val AssistantSession.text get() = answers.last().blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n") { Markdown.plainText(it.markdown) }
    /** 最近一次请求里除了提示词以外的话 */
    private val AssistantBench.sent get() = (Json.parseToJsonElement(llm.asked.last()) as JsonObject).let { r -> (r["messages"] as JsonArray).drop(1).joinToString("\n") }

    private fun AssistantBench.car(battery: Int, locked: Boolean = true, at: Long = clock.nowMillis(), parts: List<String> = listOf("energy", "doors"), times: Int = 1) = backend.reply(
        "/status", 200,
        """{"code":0,"data":{"vin":"x","batteryPercent":$battery,"rangeKm":300.0,"odometerKm":9000.0,"locked":$locked,"reported":{${parts.joinToString(",") { "\"$it\":$at" }}}}}""", times = times,
    )

    private suspend fun AssistantSession.say(b: AssistantBench, text: String, question: String = "只说一句"): String {
        b.llm.script += ScriptedLlm.say(text)
        send(question)
        return this.text
    }

    /** 查一次车况，之后模型说 [text] */
    private suspend fun AssistantSession.query(b: AssistantBench, text: String = "好的"): String {
        b.llm.script += ScriptedLlm.call("vehicle_status")
        return say(b, text, ask)
    }

    /** 先锁着、后开锁，都没过期：只认后一份。旧的引用照样能用，但带着时间 */
    @Test
    fun onlyTheNewestIsCurrent() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68, locked = true); s.query(b)
        b.clock.advanceMillis(2 * min)
        b.car(65, locked = false); s.query(b)
        assertFalse("已上锁" in s.say(b, "车门已上锁"), s.text)
        assertEquals("车门没有上锁", s.say(b, "车门没有上锁"))
        assertFalse("68" in s.say(b, "电量 68%"), s.text)
        assertEquals("电量 65%", s.say(b, "电量 65%"))
        val old = s.say(b, "电量 {{vehicle_status_1.battery_pct}}%，车门{{vehicle_status_1.doors}}")
        assertEquals(2, Regex("12月27日 \\d\\d:\\d\\d 的情况").findAll(old).count(), old)
        // 对比：两份都能用，只有旧的带时间
        val both = s.say(b, "从 {{vehicle_status_1.battery_pct}}% 到 {{vehicle_status_2.battery_pct}}%")
        assertTrue(Regex("从 68%（.*的情况） 到 65%").matches(both), both)
        assertTrue("历史" in b.sent, "也要告诉模型哪份是旧的")
    }

    /** 后查到的可能是更早上报的：按上报时间，不按查询先后 */
    @Test
    fun reportTimeDecides() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        val start = b.clock.nowMillis()
        b.car(65, locked = false); s.query(b)
        b.clock.advanceMillis(min)
        b.car(68, locked = true, at = start - min); s.query(b)
        assertEquals("电量 65%", s.say(b, "电量 {{vehicle_status_1.battery_pct}}%"))
        assertTrue("的情况" in s.say(b, "电量 {{vehicle_status_2.battery_pct}}%"), s.text)
        assertFalse("已上锁" in s.say(b, "车门已上锁"), s.text)
    }

    /** 最近一次没查到，或没有报这一项：以前的不能当作现在的 */
    @Test
    fun failedOrPartialQueryLeavesNoCurrentValue() = runTest {
        for (partial in listOf(false, true)) {
            val b = bench(); val s = b.graph.assistantSession()
            b.car(68, locked = true); s.query(b)
            b.clock.advanceMillis(min)
            val stop = if (partial) b.car(66, parts = listOf("energy")) else b.backend.fail("/status")
            s.query(b)
            stop()
            assertFalse("已上锁" in s.say(b, "车门已上锁"), "partial=$partial ${s.text}")
            assertTrue("的情况" in s.say(b, "车门{{vehicle_status_1.doors}}"), "partial=$partial ${s.text}")
            if (!partial) assertFalse("68" in s.say(b, "电量 68%"), s.text)
        }
    }

    /** 指令成功不等于车门现在是什么状态：没有新的车况之前，旧的不能用，也不能由「解锁成功」推出来 */
    @Test
    fun controlMakesOldStatusUncertain() = runTest {
        for ((state, unknown) in listOf("success" to false, "pending" to true)) {
            val b = bench(); val s = b.graph.assistantSession()
            b.car(68, locked = true); s.query(b)
            b.clock.advanceMillis(min)
            val body = """{"code":0,"data":{"id":"s","state":"$state","message":"x"}}"""
            val stops = listOf(b.backend.reply("POST ", 200, body), b.backend.reply("/commands/", 200, body), b.backend.fail("/status"))
            val order = (b.graph.vehicles.order(ControlCommand.UNLOCK) as com.carai.app.core.result.AppResult.Success).value
            b.graph.vehicles.control(order, com.carai.app.domain.verify.Approval(order, Long.MAX_VALUE))
            stops.forEach { it() }
            assertFalse("已上锁" in s.say(b, "车门已上锁"), "unknown=$unknown ${s.text}")
            assertFalse("未上锁" in s.say(b, "车门未上锁"), "指令结果不是车门状态：${s.text}")
            assertTrue("的情况" in s.say(b, "车门{{vehicle_status_1.doors}}"), s.text)
            // 没被控制的不受影响
            assertEquals("电量 68%", s.say(b, "电量 {{vehicle_status_1.battery_pct}}%"))
        }
    }

    /** 查的范围不同就不是同一份：这周和上周都是有效的，不互相替代 */
    @Test
    fun differentRangesDoNotReplaceEachOther() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.calls("trip_summary" to """{"range":"this_week"}""", "trip_summary" to """{"range":"last_week"}""")
        val text = s.say(b, "这周 {{trip_summary_1.distance_km}}，上周 {{trip_summary_2.distance_km}}", "这两段时间有什么不一样")
        assertFalse("的情况" in text || "--" in text, text)
    }

    // ---- 生成过程中 ----

    /** 一次回答分两半：前半到了以后执行 [between]，再给后半 */
    private suspend fun AssistantSession.interrupted(b: AssistantBench, first: String, second: String, between: suspend () -> Unit) = kotlinx.coroutines.coroutineScope {
        b.llm.script += ScriptedLlm.say(first).removeSuffix(ScriptedLlm.DONE)
        val gate = b.llm.pause(ScriptedLlm.say(second))
        val job = launch(start = CoroutineStart.UNDISPATCHED) { send("只说一句") }
        kotlinx.coroutines.yield()
        between()
        gate.complete(Unit)
        job.join()
    }

    @Test
    fun expiresWhileAnswering() = runTest(UnconfinedTestDispatcher()) {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68); s.query(b)
        b.clock.advanceMillis(5 * min - 1000)
        val before = s.answers.size
        s.interrupted(b, "先说电量，{{vehicle_status_1.battery_pct}}%。", "车门{{vehicle_status_1.doors}}。平时注意保养。") {
            assertTrue("68" in s.text, "过期前照常显示：${s.text}")
            b.clock.advanceMillis(2000)
        }
        assertEquals(before + 1, s.answers.size)
        assertFalse("68" in s.text || "已上锁" in s.text, s.text)
        assertTrue("平时注意保养" in s.text, "没用到数据的部分留着：${s.text}")
        assertTrue(s.answers.last().canRetry, "可以重新回答")
        // 过期的回答不会变成「永不过期」又回到上下文
        s.say(b, "好的")
        assertFalse("68" in b.sent, b.sent)

        // 重新回答：重新查，不把旧的和新的拼在一起
        b.car(41, locked = false)
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("电量 {{vehicle_status_2.battery_pct}}%")
        val asked = b.llm.asked.size
        s.retry(s.answers[before].id)
        val again = (s.answers[before].blocks.single() as MessageBlock.Text).markdown
        assertEquals("电量 41%", again)
        assertEquals(asked + 2, b.llm.asked.size, "只重新查一次")
    }

    /** 生成时车况更新了：已经写出来的那句变成当时的情况 */
    @Test
    fun newStatusArrivesWhileAnswering() = runTest(UnconfinedTestDispatcher()) {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68, locked = true); s.query(b)
        s.interrupted(b, "车门{{vehicle_status_1.doors}}。", "电量 {{vehicle_status_1.battery_pct}}%。") {
            assertEquals("车门已上锁。", s.text)
            b.clock.advanceMillis(1000)
            b.car(68, locked = false, parts = listOf("doors", "energy"))
            b.graph.vehicles.refreshStatus(fresh = true)
        }
        assertTrue(Regex("车门已上锁（.*的情况）。.*").containsMatchIn(s.text), s.text)
    }

    /** 换车、重新登录、收回授权：正在生成的停下，什么都不留 */
    @Test
    fun ownerChangesWhileAnswering() = runTest(UnconfinedTestDispatcher()) {
        val ways: Map<String, suspend (AssistantBench) -> Unit> = mapOf(
            "换车" to { it.graph.vehicles.bind("LCARA100000000009") },
            "重新登录" to { it.graph.sessionManager.logout(); it.signIn("u1") },
        )
        for ((name, way) in ways) {
            val b = bench(); val s = b.graph.assistantSession()
            b.car(68); s.query(b)
            s.interrupted(b, "电量 {{vehicle_status_1.battery_pct}}%。", "车门{{vehicle_status_1.doors}}。") { way(b) }
            assertTrue(s.answers.isEmpty(), "$name：${s.messages.value}")
            s.say(b, "电量 {{vehicle_status_1.battery_pct}}%", "今天适合洗车吗朋友")
            assertFalse("68" in s.text || "68" in b.sent, name)
        }
    }

    /** 授权是时间到了自己失效的，没有任何通知：写到一半也要停，之后也引用不到 */
    @Test
    fun accessExpiresWhileAnswering() = runTest(UnconfinedTestDispatcher()) {
        val b = AssistantBench(cloud = true)
        b.backend.reply("GET /vehicles", 200, """{"code":0,"data":[{"vin":"LGUEST00000000001","name":"朋友的车","model":"M","role":"guest","ownerName":"王","features":["lock"],"accessUntilMillis":${b.clock.nowMillis() + 2 * min},"permissions":["control","records"]}]}""", times = 1)
        b.signIn()
        val s = b.graph.assistantSession()
        b.car(68); s.query(b)
        val before = s.answers.size
        s.interrupted(b, "电量 {{vehicle_status_1.battery_pct}}%。", "车门{{vehicle_status_1.doors}}。") { b.clock.advanceMillis(2 * min) }
        assertTrue(s.answers.drop(before).none { "68" in it.toString() || "已上锁" in it.toString() }, "${s.messages.value}")
        s.say(b, "电量 {{vehicle_status_1.battery_pct}}%", "今天适合洗车吗朋友")
        assertFalse("68" in s.text || "68%" in b.sent, s.text)
    }

    /** 只有用了过期数据的那个回答失效，别的回答还在上下文里 */
    @Test
    fun onlyDependentAnswersExpire() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68); s.query(b, "电量是 {{vehicle_status_1.battery_pct}}%")
        s.say(b, "洗车记得避开中午", "今天适合洗车吗朋友")
        b.llm.script += ScriptedLlm.call("trip_summary", """{"range":"last_week"}""")
        val trip = s.say(b, "上周开了 {{trip_summary_2.distance_km}}", "总结一下上周的行程")
        b.clock.advanceMillis(5 * min)
        s.say(b, "好的")
        assertFalse("电量是" in b.sent, b.sent)
        assertTrue("避开中午" in b.sent, "不依赖数据的回答不受影响")
        assertTrue(trip in b.sent, "历史数据不过期")
    }

    /** 计算结果跟着它用的数据：旧的算出来的也是旧的，拿新旧相比的不算旧 */
    @Test
    fun calculationsFollowTheirInputs() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68); s.query(b)
        b.clock.advanceMillis(min)
        b.car(60)
        b.llm.script += ScriptedLlm.calls("vehicle_status" to "{}")
        b.llm.script += ScriptedLlm.calls("calculate" to """{"op":"subtract","a":"vehicle_status_2.battery_pct","b":"vehicle_status_1.battery_pct"}""")
        assertEquals("减少了 8%", s.say(b, "{{calculate_3.direction}}了 {{calculate_3.abs}}%", ask))
        b.clock.advanceMillis(4 * min)
        assertTrue("--" in s.say(b, "{{calculate_3.direction}}了 {{calculate_3.abs}}%"), "有一个过期就都过期：${s.text}")
    }

    /** 在手机上查的结果和模型查的一起比新旧 */
    @Test
    fun localQueriesCountToo() = runTest {
        val b = bench(); val s = b.graph.assistantSession()
        b.car(68, locked = true); s.query(b)
        b.clock.advanceMillis(min)
        b.car(65, locked = false)
        s.act(FunctionCall("vehicle_status"), "看看车况")
        assertIs<AssistantMessage.Card>(s.messages.value.last())
        assertFalse("已上锁" in s.say(b, "车门已上锁"), s.text)
    }
}
