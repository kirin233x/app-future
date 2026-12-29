package com.carai.app.domain

import com.carai.app.core.result.getOrNull
import com.carai.app.domain.config.Flags
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.vehicle.CommandCause
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.NoticeFeedback
import com.carai.app.domain.vehicle.UnlockNoticeCenter
import com.carai.app.domain.verify.Approval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch

/** 解锁连续失败的提醒：只数明确失败、只出一张、随时能撤掉，不下发任何指令 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockNoticeTest {
    private val min = 60_000L

    private suspend fun TestScope.bench(on: Boolean = true) = AssistantBench().apply {
        signIn()
        backgroundScope.launch { graph.car.unlockNotice.run() }
        runCurrent()
        graph.car.unlockNotice.setEnabled(on)
        runCurrent()
    }
    private val AssistantBench.center: UnlockNoticeCenter get() = graph.car.unlockNotice

    /** 时钟和协程的时间一起走 */
    private fun TestScope.pass(b: AssistantBench, ms: Long) {
        b.clock.advanceMillis(ms)
        advanceTimeBy(ms)
        runCurrent()
    }

    private suspend fun TestScope.tap(b: AssistantBench, state: String, command: ControlCommand = ControlCommand.UNLOCK) {
        val body = """{"code":0,"data":{"id":"s","state":"$state","message":"x"}}"""
        val stops = listOf(b.backend.reply("POST ", 200, body), b.backend.reply("/commands/", 200, body))
        val order = b.graph.vehicles.order(command).getOrNull()!!
        b.graph.vehicles.control(order, Approval(order, Long.MAX_VALUE))
        stops.forEach { it() }
        runCurrent()
    }

    /** 失败 → 重复回调 → 超时 → 第二次独立失败 → 提醒 → 成功 → 撤回 */
    @Test
    fun replayOfTheWholeStory() = runTest {
        val b = bench()
        tap(b, "failed")
        // 同一次操作又查了几遍结果
        repeat(3) { b.graph.vehicles.checkResult(b.graph.vehicles.traces().single()); runCurrent() }
        assertNull(b.center.notice.value, "一次失败不提醒")

        pass(b, min)
        tap(b, "pending")
        assertNull(b.center.notice.value, "没有结果不算失败")
        pass(b, min)
        val before = b.controls
        // 后来查清楚了：那一次是真的失败，这才是第二次独立的失败
        val answer = b.backend.reply("/commands/", 200, """{"code":0,"data":{"id":"s","state":"failed","message":"x"}}""")
        repeat(2) { b.graph.vehicles.checkResult(b.graph.vehicles.traces().last()); runCurrent() }
        answer()
        val n = assertNotNull(b.center.notice.value)
        assertEquals(2, n.failedAt.size)
        assertNull(n.cause, "没有核实的原因")
        assertEquals(before, b.controls, "提醒本身不下发")

        pass(b, min)
        tap(b, "failed")
        assertEquals(n.failedAt, b.center.notice.value?.failedAt, "再失败还是那一张")
        pass(b, min)
        tap(b, "success")
        assertNull(b.center.notice.value, "成功了就撤掉")
        val s = b.center.stats
        assertEquals(listOf(1, 1, 0, 1), listOf(s.eligible, s.shown, s.suppressed, s.laterSuccess))
    }

    @Test
    fun windowBoundary() = runTest {
        val late = bench()
        tap(late, "failed"); pass(late, 10 * min + 1); tap(late, "failed")
        assertNull(late.center.notice.value, "超过 10 分钟不算连续")
        val b = bench()
        tap(b, "failed"); pass(b, 9 * min); tap(b, "failed")
        assertNotNull(b.center.notice.value)
        pass(b, 10 * min)
        assertNotNull(b.center.notice.value)
        pass(b, 2)
        assertNull(b.center.notice.value, "过了时间自己撤掉")
        tap(b, "failed")
        assertNull(b.center.notice.value, "提醒过的不再拿来凑数")
    }

    /** 默认关闭：没有同意就不看也不计数 */
    @Test
    fun offUntilTheUserAgrees() = runTest {
        val b = AssistantBench().apply { signIn() }
        backgroundScope.launch { b.center.run() }
        repeat(2) { tap(b, "failed"); pass(b, min) }
        assertNull(b.center.notice.value)
        assertEquals(0, b.center.stats.eligible)
    }

    @Test
    fun closingSilencesForADay() = runTest {
        val b = bench()
        suspend fun twice() = repeat(2) { tap(b, "failed"); pass(b, 3 * min) }
        twice()
        b.center.close()
        assertNull(b.center.notice.value)
        twice()
        assertNull(b.center.notice.value, "一天内不再提醒")
        assertEquals(1, b.center.stats.suppressed)
        pass(b, 24 * 60 * min)
        twice()
        assertNotNull(b.center.notice.value)
        assertEquals(listOf(3, 2, 1), b.center.stats.let { listOf(it.eligible, it.shown, it.closed) })
    }

    /** 换车、退出、关开关、远程关闭：马上撤掉；换回来也不会重新出现 */
    @Test
    fun withdrawnAtOnce() = runTest {
        val ways: Map<String, suspend (AssistantBench) -> Unit> = mapOf(
            "关开关" to { it.center.setEnabled(false) },
            "远程关闭" to { it.graph.remoteConfig.override(Flags.UNLOCK_NOTICE.name, "false") },
            "换车" to { it.graph.vehicles.bind("LCARA100000000009") },
            "退出登录" to { it.graph.sessionManager.logout() },
        )
        for ((name, way) in ways) {
            val b = bench()
            repeat(2) { tap(b, "failed"); pass(b, min) }
            assertNotNull(b.center.notice.value, name)
            way(b); runCurrent()
            assertNull(b.center.notice.value, name)
        }
        val b = bench()
        val first = b.graph.vehicles.garage.value.current!!.vin
        repeat(2) { tap(b, "failed"); pass(b, min) }
        b.graph.vehicles.bind("LCARA100000000009"); runCurrent()
        b.graph.vehicles.select(first); runCurrent()
        assertNull(b.center.notice.value)
    }

    /** 两辆车各失败一次，不是连续两次；开关和计数跟着账号走 */
    @Test
    fun carsAndAccountsAreSeparate() = runTest {
        val b = bench()
        tap(b, "failed")
        b.graph.vehicles.bind("LCARA100000000009"); runCurrent()
        tap(b, "failed")
        assertNull(b.center.notice.value)
        repeat(1) { pass(b, min); tap(b, "failed") }
        assertNotNull(b.center.notice.value)
        b.graph.sessionManager.logout()
        b.signIn("u2"); runCurrent()
        assertEquals(false, b.center.enabled.value, "新账号要自己打开")
        assertEquals(0, b.center.stats.eligible)
        b.graph.sessionManager.logout()
        b.signIn("u1"); runCurrent()
        assertEquals(true, b.center.enabled.value)
        assertEquals(1, b.center.stats.shown)
    }

    /** 重启后有结果的记录没有了，不会再提醒一次；关掉的一天也还记得 */
    @Test
    fun restartDoesNotRepeat() = runTest {
        val a = bench()
        repeat(2) { tap(a, "failed"); pass(a, min) }
        a.center.close()
        val b = AssistantBench(clock = a.clock, disk = a.disk, secure = a.secure)
        backgroundScope.launch { b.center.run() }
        b.graph.vehicles.refresh(); runCurrent()
        assertTrue(b.center.enabled.value)
        assertNull(b.center.notice.value)
        repeat(2) { tap(b, "failed"); pass(b, min) }
        assertNull(b.center.notice.value, "还在一天之内")
    }

    @Test
    fun otherCommandsAndVerifiedCause() = runTest {
        val b = bench()
        repeat(2) { tap(b, "failed", ControlCommand.WINDOW_OPEN); pass(b, min) }
        assertNull(b.center.notice.value, "只看解锁")
        b.backend.reply("POST ", 200, """{"code":40301,"message":"no","data":null}""")
        repeat(2) { tap(b, "failed"); pass(b, min) }
        assertEquals(CommandCause.NO_PERMISSION, b.center.notice.value?.cause)
        b.center.feedback(NoticeFeedback.WRONG)
        assertNull(b.center.notice.value)
        assertEquals(1, b.center.stats.wrong)
    }

    // ---- AI-07 记住处理过的几次：不会一直变多，也不会因为清理又提醒一遍 ----

    /** 一批一批地独立失败，每批都提醒一次；记住的只有最近 10 分钟的 */
    @Test
    fun rememberedFailuresAreBounded() = runTest {
        val b = bench()
        repeat(30) { round ->
            repeat(2) { tap(b, "failed"); pass(b, min) }
            assertNotNull(b.center.notice.value, "第 $round 批")
            b.center.feedback(NoticeFeedback.UNSOLVED)
            assertTrue(b.center.remembered <= 10, "第 $round 批后记着 ${b.center.remembered} 次")
            pass(b, 2 * min)
        }
        assertEquals(listOf(30, 30), b.center.stats.let { listOf(it.eligible, it.shown) }, "一批只算一次")
        pass(b, 11 * min)
        tap(b, "success")
        assertEquals(0, b.center.remembered, "过了时间的都清掉")
    }

    /** 十分钟里失败得特别多，也不会超过账本的条数 */
    @Test
    fun manyFailuresInOneWindow() = runTest {
        val b = bench()
        tap(b, "failed"); tap(b, "failed")
        b.center.close()
        repeat(140) { tap(b, "failed"); pass(b, 1_000) }
        assertTrue(b.center.remembered <= 50, "记着 ${b.center.remembered} 次")
        assertNull(b.center.notice.value)
        assertEquals(1, b.center.stats.shown)
        assertEquals(71, b.center.stats.eligible, "清理以后也没有把同一次算两遍")
    }

    /** 提醒以后，在窗口的每个时刻切走再切回来、重复查结果，都不会再出一张 */
    @Test
    fun sameFailuresNeverComeBack() = runTest {
        val b = bench()
        val first = b.graph.vehicles.garage.value.current!!.vin
        b.graph.vehicles.bind("LCARA100000000009"); b.graph.vehicles.select(first); runCurrent()
        repeat(2) { tap(b, "failed") }
        b.center.feedback(NoticeFeedback.UNSOLVED)
        for (step in listOf(5 * min, 5 * min - 1, 1L, 1L, 1L)) {
            pass(b, step)
            b.graph.vehicles.select("LCARA100000000009"); runCurrent()
            b.graph.vehicles.select(first); runCurrent()
            b.graph.vehicles.traces().forEach { b.graph.vehicles.checkResult(it) }; runCurrent()
            assertNull(b.center.notice.value)
        }
        assertEquals(1, b.center.stats.eligible)
    }

    /** 提醒还在的时候又失败了，是同一个问题：说过「没解决」以后，再失败一次不够提醒，两次才算新的 */
    @Test
    fun failuresUnderAnOpenNoticeAreTheSameProblem() = runTest {
        val b = bench()
        repeat(3) { tap(b, "failed"); pass(b, min) }
        b.center.feedback(NoticeFeedback.UNSOLVED)
        tap(b, "failed")
        assertNull(b.center.notice.value, "只有一次新的失败")
        tap(b, "failed")
        assertNotNull(b.center.notice.value)
        pass(b, min)
        tap(b, "success")
        assertNull(b.center.notice.value, "成功了照样撤掉")
        assertEquals(1, b.center.stats.laterSuccess)
    }

    /** 换了账号，上一个人的不留着 */
    @Test
    fun rememberedFailuresBelongToOneLogin() = runTest {
        val b = bench()
        repeat(2) { tap(b, "failed") }
        assertEquals(2, b.center.remembered)
        b.graph.sessionManager.logout(); b.signIn("u2"); runCurrent()
        assertEquals(0, b.center.remembered)
    }
}
