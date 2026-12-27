package com.carai.app.core

import com.carai.app.core.tracker.ExposureRule
import com.carai.app.core.tracker.ExposureTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExposureTest {
    private val batches = mutableListOf<List<String>>()
    private val seen get() = batches.flatten()
    private fun TestScope.tracker() = ExposureTracker(backgroundScope, ExposureRule(0.5f, 1_000)) { batches += it }.apply { active = true }
    private fun TestScope.wait(ms: Long) { advanceTimeBy(ms); runCurrent() }

    @Test
    fun needsBothTheRatioAndTheTime() = runTest {
        val t = tracker()
        t.update("a", "49%", 0.49f)
        t.update("b", "999ms", 0.5f)
        t.update("c", "ok", 0.5f)
        wait(999)
        t.update("b", "999ms", 0f)
        wait(1)
        t.flush()
        assertEquals(listOf("ok"), seen)
        advanceUntilIdle()
        assertEquals(listOf("ok"), seen)
    }

    @Test
    fun timeMustBeContinuous() = runTest {
        val t = tracker()
        repeat(5) { t.update("a", "x", 1f); wait(600); t.update("a", "x", 0.3f); wait(100) }
        t.flush()
        assertTrue(seen.isEmpty(), "滑过几次加起来超过 1 秒也不算")
    }

    @Test
    fun hidingThePageRestartsTheClock() = runTest {
        val t = tracker()
        t.update("a", "x", 1f)
        wait(900)
        t.active = false
        wait(5_000)
        t.active = true
        wait(900); t.flush()
        assertTrue(seen.isEmpty())
        wait(100); t.flush()
        assertEquals(listOf("x"), seen)
    }

    @Test
    fun countsOnce() = runTest {
        val t = tracker()
        // 循环轮播：首尾同一张图有两份，其中一份离开不影响另一份
        t.update("first", "x", 1f); t.update("last", "x", 1f)
        wait(500)
        t.update("last", "x", 0f)
        wait(500)
        t.update("first", "x", 0f); t.update("first", "x", 1f)
        wait(2_000); t.flush()
        assertEquals(listOf("x"), seen)
    }

    @Test
    fun reportsInBatches() = runTest {
        val t = tracker()
        repeat(25) { t.update(it, "p$it", 1f) }
        wait(1_000)
        assertEquals(listOf(20), batches.map { it.size })
        wait(ExposureTracker.FLUSH_MS)
        assertEquals(listOf(20, 5), batches.map { it.size })
        t.update("z", "last", 1f)
        wait(1_000)
        t.active = false
        assertEquals("last", seen.last(), "离开时马上给出，不丢")
    }

    /** 凑批上报会晚几秒，这期间排版可能换了；看到的那一刻要马上知道 */
    @Test
    fun seenIsToldAtOnceWithWhatWasShownThen() = runTest {
        var layout = "grid"
        val at = mutableListOf<String>()
        val t = ExposureTracker(backgroundScope, ExposureRule(0.5f, 1_000), { at += "$it:$layout" }) { batches += it }.apply { active = true }
        t.update("a", "x", 1f); t.update("b", "y", 1f)
        wait(1_000)
        layout = "list"
        // z 还没看够，显示它的组件就换了一个：重新计时
        t.update("c", "z", 1f)
        wait(900)
        t.update("c", "z", 0f); t.update("d", "z", 1f)
        wait(1_000)
        assertEquals(listOf("x:grid", "y:grid", "z:list"), at)
        wait(3_000)
        assertEquals(listOf("x", "y", "z"), seen)

        // 换了排版后又看到同一条：新排版要知道，内容曝光不重复
        t.update("a", "x", 0f); t.update("e", "x", 1f)
        wait(4_000)
        assertEquals("x:list", at.last())
        assertEquals(listOf("x", "y", "z"), seen)
    }
}
