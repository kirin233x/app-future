package com.carai.app.core

import com.carai.app.core.net.BreakerPolicy
import com.carai.app.core.net.BreakerState
import com.carai.app.core.net.CircuitBreakers
import com.carai.app.core.net.isCircuitOpen
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CircuitBreakerTest {
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
    private var online = true
    private val changes = mutableListOf<BreakerState>()
    private val breakers = CircuitBreakers(clock, { online }) { _, s -> changes += s }
    private val breaker = breakers["x", BreakerPolicy(failures = 3, coolDownMs = 1_000, maxCoolDownMs = 3_000)]
    private var calls = 0

    private suspend fun call(error: AppError? = null) =
        breaker.run { calls++; if (error == null) AppResult.Success(1) else AppResult.Failure(error) }

    private val down = AppError.Http(503, "")

    @Test
    fun opensAfterFailuresInARowAndRecovers() = runTest {
        call(down); call(down); call(); call(down); call(down)
        assertFalse(breaker.state.value.isOpen, "中间成功过就重新数")
        call(AppError.Network("timeout"))
        assertTrue(breaker.state.value.isOpen)
        assertEquals("network", breaker.state.value.reason)
        calls = 0
        assertTrue(call().errorOrNull()!!.isCircuitOpen)
        assertEquals(0, calls, "停用期间不发请求")
        clock.advanceMillis(1_000)
        assertTrue(call().isSuccess)
        assertEquals(BreakerState(), breaker.state.value)
        assertEquals(listOf(true, false), changes.map { it.isOpen })
    }

    @Test
    fun coolDownGrowsUpToTheLimit() = runTest {
        repeat(3) { call(down) }
        for (expected in listOf(2_000L, 3_000L, 3_000L)) {
            clock.advanceMillis(breaker.state.value.coolDownMs)
            call(down)
            assertEquals(expected, breaker.state.value.coolDownMs)
        }
    }

    @Test
    fun onlyOneProbeAtATime() = runTest {
        repeat(3) { call(down) }
        clock.advanceMillis(1_000)
        val gate = CompletableDeferred<Unit>()
        val probe = async { breaker.run { gate.await(); AppResult.Success(1) } }
        runCurrent()
        calls = 0
        repeat(5) { assertTrue(call().errorOrNull()!!.isCircuitOpen) }
        assertEquals(0, calls)
        gate.complete(Unit)
        assertTrue(probe.await().isSuccess)
        assertTrue(call().isSuccess)
    }

    @Test
    fun cancelledProbeGivesUpItsTurn() = runTest {
        repeat(3) { call(down) }
        clock.advanceMillis(1_000)
        val probe = launch { breaker.run<Int> { CompletableDeferred<Unit>().await(); error("x") } }
        runCurrent()
        probe.cancel()
        runCurrent()
        assertTrue(call().isSuccess)
    }

    /** 熔断前发出的请求晚到，成功不能提前恢复，失败也不能延长 */
    @Test
    fun lateResultsDoNotChangeTheCoolDown() = runTest {
        val gate = CompletableDeferred<Unit>()
        val late = async { breaker.run { gate.await(); AppResult.Success(1) } }
        runCurrent()
        repeat(3) { call(down) }
        val open = breaker.state.value
        gate.complete(Unit)
        late.await()
        assertEquals(open, breaker.state.value)
    }

    @Test
    fun businessRejectionsAndOfflineDoNotCount() = runTest {
        repeat(5) { call(AppError.Business(1, "已售罄")); call(AppError.Http(404, "")); call(AppError.Unauthorized("x")) }
        online = false
        repeat(5) { call(AppError.Network("offline")) }
        assertFalse(breaker.state.value.isOpen)
        online = true
        repeat(3) { call(down) }
        clock.advanceMillis(1_000)
        online = false
        call(AppError.Network("offline"))
        assertEquals(1_000, breaker.state.value.coolDownMs, "断网时试探失败不翻倍")
        online = true
        assertTrue(call().isSuccess)
    }

    @Test
    fun sameNameSharesState() = assertSame(breaker, breakers["x"])
}
