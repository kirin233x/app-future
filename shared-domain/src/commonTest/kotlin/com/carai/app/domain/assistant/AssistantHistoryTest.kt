package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.vehicle.VehicleRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** 停止、断流重试、历史回放，以及换号、换车、收回授权时的清理 */
class AssistantHistoryTest {
    private val ref = "\$ref:"
    private fun block(id: String, text: String) = """{"id":"$id","type":"markdown","text":"$text"}"""
    private fun answer(vararg blocks: String) = ScriptedLlm.call("answer", """{"version":1,"blocks":[${blocks.joinToString(",")}]}""")
    /** 在 [last] 这一块写到一半时断开 */
    private fun cut(last: String, vararg blocks: String) = answer(*blocks, last).substringBefore(ScriptedLlm.DONE).split("\n\n").dropLast(5).joinToString("\n\n") + "\n\n"
    private val AssistantSession.last get() = messages.value.last()
    private val AssistantSession.answer get() = assertIs<AssistantMessage.Answer>(last, last.toString())
    private val AssistantSession.shown get() = messages.value.filter { m -> m !is AssistantMessage.Reply || "你好" !in m.text }
    private suspend fun cloudBench() = AssistantBench(cloud = true).apply { signIn() }
    private fun AssistantBench.stored(user: String = "u1") = graph.core.accounts.of(user).getString("assistant.history").orEmpty()

    @Test
    fun brokenAnswerKeepsWholeBlocksAndCanBeCompleted() = runTest {
        val b = cloudBench()
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += cut(block("b", "后面这一段没有写完就断了，比较长一些"), block("a", "电量 {{vehicle_status_1.battery_pct}}%"))
        s.send("总结一下我的车现在怎么样")
        val before = s.answer
        assertTrue(assertIs<MessageBlock.Text>(before.blocks.first()).markdown.startsWith("电量"))
        assertTrue(before.canRetry)
        val reads = b.backend.requests.size

        // 补上：只问模型，数据还在，不重新查；第一块原样
        b.llm.script += answer(block("b", "可以出门"))
        s.retry(before.id)
        assertEquals(before.blocks.first(), s.answer.blocks.first())
        assertEquals("可以出门", assertIs<MessageBlock.Text>(s.answer.blocks.last()).markdown)
        assertEquals(before.id, s.answer.id)
        assertFalse(s.answer.canRetry)
        assertEquals(reads, b.backend.requests.size, "数据没有重新查")
        assertEquals(0, b.writes.size)
    }

    /** 重试时模型想控车也不行，失败了保留原来的样子 */
    @Test
    fun retryOnlyReads() = runTest {
        val b = cloudBench()
        val s = b.graph.assistantSession()
        b.llm.script += answer(block("a", "第一段"), """{"id":"x","type":"card","node":{"type":"不存在"}}""", block("c", "第三段"))
        s.send("总结一下我的车现在怎么样")
        val before = s.answer
        repeat(6) { b.llm.script += ScriptedLlm.call("vehicle_unlock") }
        s.retry(before.id)
        assertEquals(before, s.last)
        assertEquals(0, b.controls)
        b.llm.script.clear()
        b.llm.script += answer(block("b", "第二段"))
        s.retry(before.id)
        assertEquals(listOf("第一段", "第二段", "第三段"), s.answer.blocks.map { assertIs<MessageBlock.Text>(it).markdown })
    }

    @Test
    fun stopEndsTheAnswerAndTheNextOneWorks() = runTest(UnconfinedTestDispatcher()) {
        val b = cloudBench()
        val s = b.graph.assistantSession()
        val gate = b.backend.holdRequest("/status")
        b.llm.script += ScriptedLlm.call("vehicle_status")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { s.send("总结一下我的车现在怎么样") }
        assertEquals("正在查询" + b.graph.assistant["vehicle_status"]!!.title, assertIs<AssistantMessage.Thinking>(s.last).doing)
        s.stop()
        job.join()
        assertFalse(job.isCancelled, "只停这一句，页面的协程照常")
        assertFalse(s.busy.value)
        assertEquals("已停止", assertIs<AssistantMessage.Reply>(s.last).text)
        gate.stop()
        s.send("我的车现在怎么样")
        assertIs<AssistantMessage.Card>(s.last)
    }

    /** 指令已经发出再按停止：不能说已撤销 */
    @Test
    fun stoppingASentCommandDoesNotClaimItWasUndone() = runTest(UnconfinedTestDispatcher()) {
        val b = cloudBench()
        val s = b.graph.assistantSession()
        b.backend.holdRequest("/commands")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { s.send("打开空调") }
        assertTrue(s.busy.value)
        s.stop()
        job.join()
        val text = assertIs<AssistantMessage.Reply>(s.last).text
        assertTrue("可能已经发出" in text && "收不回来" in text, text)
    }

    /** 关掉再打开：看得到上次的回答，没有按钮，不重新查，也不会问模型 */
    @Test
    fun historyIsReadOnlyAndNeverRunsAnything() = runTest {
        val b = cloudBench()
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += answer(
            block("a", "电量 {{vehicle_status_1.battery_pct}}%"),
            """{"id":"b","type":"card","node":{"type":"Column","children":[{"type":"Metric","props":{"label":"电量","value":"${ref}vehicle_status_1.battery_pct","unit":"%"}},{"type":"Button","props":{"label":"开锁"},"action":{"tool":"vehicle_unlock","args":{}}}]}}""",
        )
        val first = b.graph.assistantSession()
        first.send("总结一下我的车现在怎么样，我的电话 13812345678")
        first.send("解锁车辆")
        assertIs<AssistantMessage.Confirm>(first.last)
        val battery = b.graph.vehicles.status.value!!.batteryPercent

        val stored = b.stored()
        listOf("vehicle_unlock", "13812345678", "range_km", b.graph.vehicles.garage.value.current!!.vin).forEach { assertFalse(it in stored, "不该存 $it：$stored") }
        val seen = b.backend.requests.size
        val asked = b.llm.asked.size

        val later = b.graph.assistantSession()
        assertTrue(later.messages.value.none { it is AssistantMessage.Confirm })
        val old = later.shown.filterIsInstance<AssistantMessage.Answer>()
        assertTrue(old.all { it.pastAt == b.clock.nowMillis() }, "要标出是什么时候的")
        assertTrue(assertIs<MessageBlock.Text>(old[0].blocks[0]).markdown.contains("$battery"))
        val card = assertIs<MessageBlock.Card>(old[0].blocks[1])
        card.node.walk { assertEquals(null, it.action); assertNotEquals("Button", it.type) }
        assertEquals(battery.toDouble(), Binder.number(card.node.children.single().props["value"], card.data))
        assertTrue(assertIs<MessageBlock.Text>(old[1].blocks[0]).markdown.endsWith("没有执行"))
        old.forEach { later.retry(it.id) }
        assertEquals(seen to asked, b.backend.requests.size to b.llm.asked.size)

        // 接着聊，两次的都在；清空以后都没有
        later.send("我的车现在怎么样")
        assertEquals(3, b.graph.assistantSession().messages.value.count { it is AssistantMessage.User })
        later.clear()
        assertEquals("", b.stored())
        assertTrue(b.graph.assistantSession().shown.isEmpty())
    }

    @Test
    fun unknownOrOldHistoryIsDropped() = runTest {
        val b = cloudBench()
        b.graph.assistantSession().send("我的车现在怎么样")
        val good = b.stored()
        listOf("不是 JSON", "{}", good.replace("\"version\":1", "\"version\":9")).forEach {
            b.graph.core.accounts.of("u1").putString("assistant.history", it)
            assertTrue(b.graph.assistantSession().shown.isEmpty(), it.take(20))
        }
        b.graph.core.accounts.of("u1").putString("assistant.history", good)
        assertTrue(b.graph.assistantSession().shown.isNotEmpty())
        b.clock.advanceMillis(8 * 24 * 3600_000L)
        assertTrue(b.graph.assistantSession().shown.isEmpty(), "太久以前的不显示")
    }

    /** 换号、换车、权限变了：正在显示的、模型记得的、存下来的都清掉。没有打开助手时由启动任务清理 */
    @Test
    fun changesOfOwnerClearEverything() = runTest(UnconfinedTestDispatcher()) {
        val changes: List<Pair<String, suspend (AssistantBench) -> Unit>> = listOf(
            "退出登录" to { b -> b.graph.sessionManager.logout() },
            "换账号" to { b -> b.graph.sessionManager.logout(); b.signIn("u2") },
            "重新登录同一个账号" to { b -> b.graph.sessionManager.logout(); b.signIn("u1") },
            "换车" to { b -> b.graph.vehicles.bind("LCARA100000000009") },
        )
        for ((name, change) in changes) for (open in listOf(true, false)) {
            val b = cloudBench()
            val watch = backgroundScope.launch { b.graph.assistantHistory().follow() }
            val s = b.graph.assistantSession()
            val page = backgroundScope.launch { if (open) s.follow() }
            b.llm.script += ScriptedLlm.call("vehicle_status")
            b.llm.script += ScriptedLlm.say("电量 {{vehicle_status_1.battery_pct}}%")
            s.send("总结一下我的车现在怎么样")
            assertTrue(b.stored().isNotEmpty(), name)
            change(b)
            assertEquals("", b.stored(), "$name 要删掉存下来的")
            if (open) assertTrue(s.shown.isEmpty(), "$name 屏幕上不能留着")
            b.llm.script += ScriptedLlm.say("{{vehicle_status_1.battery_pct}}")
            s.send("随便聊一句今天的心情")
            assertFalse("之前查到的数据" in b.llm.asked.last(), "$name 模型不能记得以前的数据")
            assertTrue(assertIs<MessageBlock.Text>(s.answer.blocks.single()).markdown == Binder.MISSING, name)
            assertFalse("总结一下我的车" in b.llm.asked.last(), "$name 模型不能记得以前的话")
            page.cancel(); watch.cancel()
        }
    }

    /** 查询还没回来就换了账号：不显示，也不存 */
    @Test
    fun lateResultOfThePreviousAccountIsDropped() = runTest(UnconfinedTestDispatcher()) {
        val b = cloudBench()
        val s = b.graph.assistantSession()
        b.backend.holdRequest("/status")
        b.llm.script += ScriptedLlm.call("vehicle_status")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { s.send("总结一下我的车现在怎么样") }
        b.graph.sessionManager.logout()
        job.join()
        assertTrue(s.shown.isEmpty(), s.shown.toString())
        assertEquals("" to "", b.stored("u1") to b.graph.core.accounts.of(null).getString("assistant.history").orEmpty())
    }

    /** 刚登录、刚拿到车：对话要留着，「继续」才接得上 */
    @Test
    fun signingInKeepsTheConversation() {
        val guest = AssistantOwner()
        val user = AssistantOwner("u1", 1)
        val car = user.copy(vin = "V1", access = "owner")
        assertFalse(guest.leftFor(user) || user.leftFor(car) || guest.leftFor(car))
        assertTrue(car.leftFor(car.copy(access = "guest")) && car.leftFor(user) && car.leftFor(guest) && user.leftFor(user.copy(loginId = 2)))
    }

    /** 存着的是别的权限下的对话：进程重启后也不显示 */
    @Test
    fun historyFromOtherPermissionsIsNotShown() = runTest {
        val b = cloudBench()
        var owner = AssistantOwner("u1", 1, "V1", VehicleRole.OWNER.id)
        fun history() = AssistantHistory(b.graph.core.accounts, b.clock, { b.graph.cardComponents }, AssistantOwners { owner })
        fun load() = history().load { 1 }
        history().save(listOf(AssistantMessage.User(1, "胎压多少"), AssistantMessage.Reply(2, "正常")), owner)
        assertEquals(2, load().size)
        owner = owner.copy(loginId = 7)
        assertEquals(2, load().size, "进程重启后登录序号会变，不影响")
        for (o in listOf(owner.copy(access = "guest"), owner.copy(vin = "V2"), AssistantOwner("u2", 1, "V1", "owner"))) {
            owner = o
            assertTrue(load().isEmpty(), "$o")
        }
    }
}
