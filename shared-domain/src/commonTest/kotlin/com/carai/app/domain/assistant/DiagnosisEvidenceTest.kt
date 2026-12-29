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

    /** 控车页自己确认刚发出的结果，不需要查看记录的权限 */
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
}
