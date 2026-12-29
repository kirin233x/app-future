package com.carai.app.domain.assistant

import com.carai.app.core.json.asString
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.verify.Approval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** 诊断的依据：有没有权限看、指的是不是同一次、判定用的那条在不在。问法和结论见 [CommandDiagnosisTest] */
class DiagnosisEvidenceTest {
    private val ask = "为什么我解锁不了"
    private val min = 60_000L

    private fun AssistantBench.record(id: String, at: Long, state: String, command: String = "unlock") =
        """{"id":"$id","command":"$command","state":"$state","operator":"家人","message":"","createdAtMillis":$at}"""

    private fun AssistantBench.records(vararg items: String) = backend.reply("/commands?", 200, """{"code":0,"data":{"items":[${items.joinToString(",")}],"nextKey":null}}""")

    private suspend fun AssistantBench.send(command: ControlCommand, state: String) {
        val body = """{"code":0,"data":{"id":"srv-${clock.nowMillis()}","state":"$state","message":""}}"""
        val stops = listOf(backend.reply("POST ", 200, body), backend.reply("/commands/", 200, body))
        val order = graph.vehicles.order(command).getOrNull()!!
        graph.vehicles.control(order, Approval(order, Long.MAX_VALUE))
        stops.forEach { it() }
    }

    /** 朋友授权的车，[until] 到期 */
    private fun AssistantBench.shared(permissions: List<String>, until: Long = 0) = backend.reply(
        "GET /vehicles", 200,
        """{"code":0,"data":[{"vin":"LGUEST00000000001","name":"朋友的车","model":"M","role":"guest","ownerName":"王","features":["lock"],"accessUntilMillis":$until,"permissions":[${permissions.joinToString(",") { "\"$it\"" }}]}]}""", times = 1,
    )

    private suspend fun guest(permissions: List<String>, until: Long = 0, cloud: Boolean = false) = AssistantBench(cloud = cloud).apply { shared(permissions, until); signIn() }

    private val AssistantSession.last get() = messages.value.last()
    private val AssistantSession.card get() = assertIs<AssistantMessage.Card>(last, last.toString())
    private val AssistantSession.said get() = when (val m = last) { is AssistantMessage.Card -> m.text; is AssistantMessage.Reply -> m.text; else -> error("$m") }
    private val AssistantMessage.Card.found get() = data.resolve("diagnosis") as JsonObject
    private fun AssistantMessage.Card.buttons(tool: String) = buildList { node.walk { n -> n.action?.takeIf { it.tool == tool }?.let { a -> add(FunctionCall(a.tool, a.args.mapValues { it.value.asString().orEmpty() })) } } }

    /** 查这一次操作结果的请求 */
    private val AssistantBench.checks get() = backend.requests.count { it.startsWith("GET") && "/commands/" in it }

    // ---- AI-02 再查一次结果也要有查看记录的权限 ----

    /** 有结果未知的操作，和它卡片上的「再查一次结果」 */
    private suspend fun AssistantBench.unknownResult(s: AssistantSession): FunctionCall {
        records()
        send(ControlCommand.UNLOCK, "pending")
        s.send(ask)
        return s.card.buttons("command_result").single()
    }

    /** 旧卡片还在时授权变成只能控车：一次都不查，也不拿手机里的记录回答 */
    @Test
    fun recheckNeedsPermissionBeforeAsking() = runTest {
        for (left in listOf(listOf("control"), emptyList())) {
            val b = guest(listOf("control", "records"))
            val again = b.unknownResult(b.graph.assistantSession())
            b.shared(left)
            b.graph.vehicles.refresh()
            val (checks, controls) = b.checks to b.controls
            val reply = b.graph.assistant[again.name]!!.execute(again)
            assertEquals(checks, b.checks, "没有权限就不能查")
            assertFalse("解锁" in reply.text, reply.text)
            assertEquals(controls, b.controls)
        }
    }

    /** 授权到期是时间到了，没有任何刷新 */
    @Test
    fun recheckNoticesExpiryByItself() = runTest {
        val until = AssistantBench().clock.nowMillis() + 5 * min
        val b = guest(listOf("control", "records"), until)
        val again = b.unknownResult(b.graph.assistantSession())
        b.clock.advanceMillis(5 * min)
        val checks = b.checks
        val reply = b.graph.assistant[again.name]!!.execute(again)
        assertEquals(checks, b.checks)
        assertFalse("解锁" in reply.text, reply.text)
    }

    /** 请求发出后，回来之前：到期、收回、换车、重新登录，结果都不显示、不进上下文 */
    @Test
    fun lateRecheckIsDropped() = runTest(UnconfinedTestDispatcher()) {
        val until = AssistantBench().clock.nowMillis() + 5 * min
        val changes: Map<String, suspend (AssistantBench) -> Unit> = mapOf(
            "到期" to { it.clock.advanceMillis(5 * min) },
            "收回" to { it.shared(listOf("control"), until); it.graph.vehicles.refresh() },
            "换车" to { it.graph.vehicles.bind("LCARA100000000009") },
            "重新登录" to { it.graph.sessionManager.logout(); it.signIn("u1") },
        )
        for ((name, change) in changes) {
            val b = guest(listOf("control", "records"), until, cloud = true)
            val s = b.graph.assistantSession()
            val again = b.unknownResult(s)
            val gate = b.backend.holdResponse("GET /vehicles/LGUEST00000000001/commands/")
            val job = launch(start = CoroutineStart.UNDISPATCHED) { s.act(again, "再查一次结果") }
            assertTrue(s.busy.value, "$name：请求要卡在路上")
            change(b)
            gate.release()
            job.join()
            assertTrue(s.messages.value.none { it is AssistantMessage.Reply && ("还是没有结果" in it.text || "查到了" in it.text) }, "$name：${s.messages.value}")
            b.llm.script += ScriptedLlm.say("好的")
            s.send("今天适合洗车吗朋友")
            assertFalse("之前查到的数据" in b.llm.asked.last(), name)
            assertEquals(1, b.backend.requests.count { it.startsWith("POST") && it.endsWith("/commands") }, "$name：没有另外下发")
        }
    }

    /** 控车按钮自己确认刚发出的结果，不需要查看记录的权限 */
    @Test
    fun ordinaryControlStillChecksItsOwnResult() = runTest {
        val b = guest(listOf("control"))
        val order = b.graph.vehicles.order(ControlCommand.UNLOCK).getOrNull()!!
        val stop = b.backend.reply("POST ", 200, """{"code":0,"data":{"id":"srv","state":"pending"}}""")
        b.graph.vehicles.control(order, Approval(order, Long.MAX_VALUE))
        stop()
        b.backend.reply("/commands/", 200, """{"code":0,"data":{"id":"srv","state":"success"}}""")
        assertIs<AppResult.Success<*>>(b.graph.vehicles.checkResult(order))
    }

    // ---- AI-04 指的是哪一次，只认编号，不认时间 ----

    private fun AssistantMessage.Card.lines() = (found["events"] as JsonArray).map { (it as JsonObject)["line"].asString()!! }
    private fun AssistantMessage.Card.str(key: String) = found[key].asString()
    /** 「选一下是哪一次」的几个按钮，和列出来的顺序一致 */
    private val AssistantSession.choices get() = card.buttons("command_diagnose")

    /** 同一毫秒发出的两条不同指令：选哪条，再查、反馈就是哪条 */
    @Test
    fun sameMomentDifferentCommands() = runTest {
        val b = AssistantBench().apply { signIn(); records() }
        b.send(ControlCommand.UNLOCK, "pending")
        b.send(ControlCommand.AC_ON, "pending")
        val s = b.graph.assistantSession()
        s.act(FunctionCall("command_diagnose"), "控车失败的原因")
        assertEquals(2, s.choices.size, s.said)
        val (choices, lines) = s.choices to s.card.lines()
        for ((i, name) in lines.withIndex().map { (i, l) -> i to l.substringBefore('：') }) {
            s.act(choices[i], "选")
            val c = s.card
            assertEquals(name, c.str("command"), "第 $i 条")
            val draft = assertIs<AssistantReply.Open>(b.graph.assistant["command_support"]!!.execute(c.buttons("command_support").single())).params.getValue("content")
            assertTrue(draft.startsWith(name), "第 $i 条：$draft")
            s.act(c.buttons("command_result").single(), "再查一次结果")
            assertTrue(name in s.said, "第 $i 条：${s.said}")
        }
        assertEquals(2, lines.map { it.substringBefore('：') }.distinct().size)
    }

    /** 服务端的记录和手机上的时间一样，也不会互相顶替 */
    @Test
    fun sameMomentDifferentSources() = runTest {
        val b = AssistantBench().apply { signIn() }
        b.send(ControlCommand.UNLOCK, "failed")
        b.records(b.record("r1", b.clock.nowMillis(), "success", "lock"))
        val s = b.graph.assistantSession()
        s.send(ask)
        assertTrue("在这部手机上" in s.said, s.said)
        val draft = assertIs<AssistantReply.Open>(b.graph.assistant["command_support"]!!.execute(s.card.buttons("command_support").single())).params.getValue("content")
        assertTrue(draft.startsWith("解锁：失败"), draft)
    }

    /** 两条用车记录时间一样：列出来的顺序变了，按钮指的还是原来那条 */
    @Test
    fun orderOfRecordsDoesNotMatter() = runTest {
        val b = AssistantBench().apply { signIn() }
        val at = b.clock.nowMillis() - 5 * min
        val (one, two) = b.record("r1", at, "failed") to b.record("r2", at, "success")
        val stop = b.records(one, two)
        val s = b.graph.assistantSession()
        s.send(ask)
        val (choices, lines) = s.choices to s.card.lines()
        assertEquals(2, choices.size)
        stop()
        b.records(two, b.record("r3", at, "pending"), one)
        choices.forEachIndexed { i, c ->
            s.act(c, "选")
            assertTrue(s.card.str("result")!! in lines[i], "${lines[i]} / ${s.said}")
        }
    }

    /** 同一条指令连着做了几次：先问是哪一次；说了「刚才」就是最近一次 */
    @Test
    fun repeatedCommandIsAsked() = runTest {
        val b = AssistantBench().apply { signIn(); records() }
        b.send(ControlCommand.UNLOCK, "failed")
        b.clock.advanceMillis(min)
        b.send(ControlCommand.UNLOCK, "success")
        b.clock.advanceMillis(min)
        val s = b.graph.assistantSession()
        s.send(ask)
        assertTrue("不止一次" in s.said, s.said)
        s.act(s.choices[1], "选")
        assertTrue("2 分钟前" in s.said && "失败" in s.said, s.said)
        listOf("刚才为什么解锁不了", "最近一次为什么解锁不了").forEach {
            s.send(it)
            assertTrue("1 分钟前" in s.said && "成功" in s.said, "$it：${s.said}")
        }
    }

    /** 记录没有了、换了登录、编号是编的：要重新问，不会按时间找一条差不多的 */
    @Test
    fun staleReferencesAreRefused() = runTest {
        val b = AssistantBench().apply { signIn(); records() }
        b.send(ControlCommand.UNLOCK, "failed")
        val at = b.clock.nowMillis()
        val s = b.graph.assistantSession()
        s.send(ask)
        val old = s.card.buttons("command_support").single()
        val diagnose = b.graph.assistant["command_diagnose"]!!
        suspend fun refused(call: FunctionCall, why: String) {
            for (f in listOf(diagnose, b.graph.assistant["command_support"]!!, b.graph.assistant["command_result"]!!)) {
                val reply = f.execute(call.copy(name = f.name))
                assertTrue("重新问" in reply.text, "$why ${f.name}：${reply.text}")
            }
        }
        // 手机上的过了 10 分钟就没有了，服务端恰好有一条同一时间的
        b.clock.advanceMillis(10 * min)
        b.records(b.record("r1", at, "success"))
        refused(old, "过期")
        refused(FunctionCall("x", old.args.mapValues { (k, v) -> if (k == "about") v else "$at" }), "用时间冒充")

        b.send(ControlCommand.UNLOCK, "failed")
        val again = b.graph.assistantSession().apply { send("刚才为什么解锁不了") }.card.buttons("command_support").single()
        b.graph.sessionManager.logout()
        b.signIn("u1")
        refused(again, "重新登录")
    }

    /** 模型看不到编号 */
    @Test
    fun referencesAreNotGivenToTheModel() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.send(ControlCommand.UNLOCK, "failed")
        b.clock.advanceMillis(min)
        b.send(ControlCommand.UNLOCK, "failed")
        b.records(b.record("record-1", b.clock.nowMillis(), "failed"))
        val s = b.graph.assistantSession()
        s.send(ask)
        val refs = s.choices.map { c -> c.args.filterKeys { it != "about" && it != "range" }.values.single() }
        b.llm.script += ScriptedLlm.call("command_diagnose", """{"about":"unlock"}""")
        b.llm.script += ScriptedLlm.say("好的")
        s.send("总结一下解锁为什么失败")
        val ids = refs + "record-1" + "srv-" + b.graph.vehicles.traces().map { it.operationId } + b.graph.vehicles.traces().map { it.at.toString() }
        b.llm.asked.forEach { asked -> ids.forEach { assertFalse(it in asked, it) } }
    }

    // ---- AI-05 判定用的那条依据要留着 ----

    /** 解锁成功 → 锁车成功 → 又失败了好几次，问的是第一次 */
    @Test
    fun reversalKeepsItsEvidence() = runTest {
        for ((failures, locks) in listOf(3 to 1, 4 to 1, 5 to 1, 6 to 1, 9 to 1, 6 to 3)) {
            val name = "$failures 次失败，$locks 次锁车"
            val b = AssistantBench().apply { signIn() }
            val start = b.clock.nowMillis()
            // 先选中第一次解锁
            val stop = b.records(b.record("u0", start, "success"), b.record("u1", start - min, "failed"))
            val s = b.graph.assistantSession()
            s.send(ask)
            val first = s.choices[0]
            stop()
            val list = listOf(b.record("u0", start, "success")) + (1..locks).map { b.record("l$it", start + it * min, "success", "lock") } + (1..failures).map { b.record("f$it", start + (10 + it) * min, "failed") }
            b.records(*list.reversed().toTypedArray())
            b.clock.advanceMillis(30 * min)
            s.act(first, "选")
            assertTrue("30 分钟前" in s.said && "成功了" in s.said, "$name：${s.said}")
            assertTrue("${30 - locks} 分钟前又上锁了" in s.said, "$name：要用最后一次锁车的时间：${s.said}")
            val events = (s.card.found["events"] as JsonArray).map { it as JsonObject }
            assertTrue(events.size <= 6, name)
            assertTrue(events.any { it["command"].asString() == "解锁" && it["result"].asString() == "成功" }, "$name：问的那次要在时间线上")
            assertTrue(events.any { it["command"].asString() == "上锁" && it["minutes_ago"].asString() == "${30 - locks}" }, "$name：判定依据要在时间线上")
            assertEquals(events.map { it["minutes_ago"].asString()!!.toInt() }.sortedDescending(), events.map { it["minutes_ago"].asString()!!.toInt() }, name)
        }
    }

    /** 用车记录没查到：不知道之后有没有锁过，不能说没问题 */
    @Test
    fun missingRecordsMeanUncertain() = runTest {
        val b = AssistantBench().apply { signIn() }
        b.send(ControlCommand.UNLOCK, "success")
        b.backend.fail("/commands?")
        val s = b.graph.assistantSession()
        s.send(ask)
        assertTrue("无法确认" in s.said && "没有查到失败" !in s.said, s.said)
    }

    /** 手机上成功过，后面的记录很多，云端查也不会出错 */
    @Test
    fun cloudGetsTheSameReversal() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.send(ControlCommand.UNLOCK, "success")
        val start = b.clock.nowMillis()
        b.records(*((1..7).map { b.record("f$it", start + (1000L * it) + min, "failed") }.reversed() + b.record("l1", start + 30_000, "success", "lock")).toTypedArray())
        b.clock.advanceMillis(5 * min)
        b.llm.script += ScriptedLlm.call("command_diagnose", """{"about":"unlock"}""")
        b.llm.script += ScriptedLlm.say("{{command_diagnose_1.note}}")
        val s = b.graph.assistantSession()
        s.send("总结一下解锁为什么失败")
        assertTrue("又上锁了" in s.messages.value.last().toString(), s.messages.value.last().toString())
        assertEquals(1, b.controls)
    }
}
