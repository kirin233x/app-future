package com.carai.app.core

import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupState
import com.carai.app.core.startup.StartupTask
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StartupTest {
    private val ran = mutableListOf<String>()
    private val startup = CoreGraph.forTest().startup

    private fun task(
        name: String, stage: StartupStage = StartupStage.AFTER_PAGE, reasons: Set<LaunchReason> = setOf(LaunchReason.NORMAL),
        after: Set<String> = emptySet(), needsPrivacy: Boolean = false, work: suspend () -> Unit = {},
    ) = StartupTask(name, stage, reasons, after, needsPrivacy) { work(); ran += name }

    private fun TestScope.begin(vararg tasks: StartupTask) {
        startup.register(tasks.toList())
        startup.start(backgroundScope)
    }

    @Test
    fun stagesRunInOrder() = runTest {
        begin(task("idle1", StartupStage.IDLE) { delay(50) }, task("idle2", StartupStage.IDLE), task("after"), task("before", StartupStage.BEFORE_PAGE), task("process", StartupStage.PROCESS))
        assertEquals(listOf("process"), ran, "还不知道为什么被拉起，只执行公共的")
        startup.launch(LaunchReason.NORMAL)
        assertEquals(listOf("process", "before"), ran, "首页创建前的任务同步执行完")
        runCurrent()
        assertEquals(2, ran.size)
        startup.onPageShown()
        runCurrent()
        assertEquals("after", ran.last())
        advanceTimeBy(3_020)
        assertEquals("after", ran.last(), "空闲任务一个接一个")
        advanceTimeBy(100)
        assertEquals(listOf("idle1", "idle2"), ran.takeLast(2))
        startup.launch(LaunchReason.NORMAL)
        runCurrent()
        assertEquals(5, ran.size, "执行过的不重复")
    }

    @Test
    fun backgroundLaunchRunsOnlyWhatItNeeds() = runTest {
        val ble = setOf(LaunchReason.BLUETOOTH)
        begin(task("ads"), task("push", reasons = setOf(LaunchReason.NORMAL, LaunchReason.PUSH)), task("keys"), task("unlock", reasons = ble, after = setOf("keys")), task("log_unlock", StartupStage.IDLE, ble))
        startup.launch(LaunchReason.BLUETOOTH)
        runCurrent()
        assertEquals(listOf("keys", "unlock", "log_unlock"), ran, "依赖自动带上，没有界面就不等首帧")
        // 之后用户打开了界面
        startup.launch(LaunchReason.NORMAL)
        startup.onPageShown()
        runCurrent()
        assertEquals(listOf("ads", "push"), ran.takeLast(2))
        assertEquals(5, ran.size)
    }

    @Test
    fun failureStopsOnlyDependents() = runTest {
        begin(task("bad") { error("坏了") }, task("child", after = setOf("bad")), task("other"))
        startup.launch(LaunchReason.PUSH)
        startup.launch(LaunchReason.NORMAL)
        startup.onPageShown()
        runCurrent()
        assertEquals(listOf("other"), ran)
        assertEquals(mapOf("bad" to StartupState.FAILED, "child" to StartupState.SKIPPED, "other" to StartupState.DONE), startup.records.value.associate { it.name to it.state })
    }

    @Test
    fun slowTaskDoesNotBlockOthersAndDependentsWait() = runTest {
        begin(task("slow") { delay(500) }, task("next", after = setOf("slow")), task("fast"))
        startup.launch(LaunchReason.NORMAL)
        startup.onPageShown()
        runCurrent()
        assertEquals(listOf("fast"), ran)
        advanceTimeBy(501)
        assertEquals(listOf("fast", "slow", "next"), ran)
    }

    @Test
    fun waitsForPrivacyAndForThePage() = runTest {
        val agreed = CompletableDeferred<Unit>()
        startup.awaitPrivacy = { agreed.await() }
        begin(task("sdk", needsPrivacy = true), task("local"))
        startup.launch(LaunchReason.NORMAL)
        advanceTimeBy(7_000)
        assertTrue(ran.isEmpty())
        advanceTimeBy(1_001)
        assertEquals(listOf("local"), ran, "一直没有首帧通知时不会永远等下去")
        agreed.complete(Unit)
        runCurrent()
        assertEquals(listOf("local", "sdk"), ran)
    }

    @Test
    fun longRunningWorkGoesIntoTheScope() = runTest {
        startup.register(listOf(StartupTask("socket", StartupStage.AFTER_PAGE) { scope -> scope.launch { awaitCancellation() } }, task("next", after = setOf("socket"))))
        startup.start(backgroundScope)
        startup.launch(LaunchReason.NORMAL)
        startup.onPageShown()
        runCurrent()
        assertEquals(listOf("next"), ran)
    }

    @Test
    fun wrongDefinitionsFailLoudly() = runTest {
        assertFailsWith<IllegalArgumentException> { startup.register(listOf(task("a"), task("a"))) }
        fun launching(vararg tasks: StartupTask) = CoreGraph.forTest().startup.run { register(tasks.toList()); launch(LaunchReason.NORMAL) }
        assertFailsWith<IllegalArgumentException> { launching(task("x", after = setOf("missing"))) }
        assertFailsWith<IllegalArgumentException> { launching(task("x", after = setOf("y")), task("y", after = setOf("x"))) }
        assertFailsWith<IllegalArgumentException> { launching(task("early", StartupStage.BEFORE_PAGE, after = setOf("late")), task("late", StartupStage.IDLE)) }
    }
}
