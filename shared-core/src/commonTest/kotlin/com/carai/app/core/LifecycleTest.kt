package com.carai.app.core

import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.SystemState
import com.carai.app.core.time.FixedClock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LifecycleTest {
    @Test
    fun reportsTimeAwayOnReturn() {
        val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
        val system = FakeSystemService()
        val core = CoreGraph.forTest(clock = clock, systemService = system)
        core.observeSystem()
        val away = mutableListOf<Long>()
        val cancel = core.lifecycle.onReturn { away += it }
        system.emit(SystemState(foreground = true)) // 启动时重复上报不算「回来」
        system.emit(SystemState(foreground = false))
        assertFalse(core.lifecycle.foreground.value)
        clock.advanceMillis(30_000)
        system.emit(SystemState(foreground = true))
        cancel()
        system.emit(SystemState(foreground = false))
        system.emit(SystemState(foreground = true))
        assertEquals(listOf(30_000L), away)
    }

    /** 系统没告诉之前是「不知道」，不能当成没开：页面这时要用打开时的状态 */
    @Test
    fun screenReaderCanBeTurnedOnAndOffWhileRunning() {
        val system = FakeSystemService()
        val core = CoreGraph.forTest(systemService = system)
        core.observeSystem()
        system.emit(SystemState(dark = true))
        assertEquals(null, core.screenReader.value)
        system.emit(SystemState(screenReader = true))
        assertEquals(true, core.screenReader.value)
        system.emit(SystemState(screenReader = false))
        assertEquals(false, core.screenReader.value)
    }

    @Test
    fun reduceMotionFollowsSystemOrSetting() {
        val system = FakeSystemService()
        val core = CoreGraph.forTest(systemService = system)
        core.observeSystem()
        assertFalse(core.theme.reduceMotion.value)
        core.theme.setReduceMotion(true)
        system.emit(SystemState(reduceMotion = false))
        assertTrue(core.theme.reduceMotion.value)
        core.theme.setReduceMotion(false)
        assertFalse(core.theme.reduceMotion.value)
        system.emit(SystemState(reduceMotion = true))
        assertTrue(core.theme.reduceMotion.value)
    }
}
