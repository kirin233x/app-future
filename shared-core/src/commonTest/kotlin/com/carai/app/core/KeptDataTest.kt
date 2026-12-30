package com.carai.app.core

import com.carai.app.core.cache.KeptData
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeptDataTest {
    private var calls = 0
    private var key: Any? = "a"
    private var next: AppResult<String>? = null
    private val kept = KeptData({ key }) { calls++; next ?: AppResult.Success("v$calls") }

    @Test
    fun loadsOnceAndRefreshesOnlyWhenAsked() = runTest {
        assertNull(kept.current)
        repeat(3) { assertEquals("v1", kept.ensure().getOrNull()) }
        assertEquals(1, calls)
        assertEquals("v2", kept.refresh().getOrNull())
        assertEquals("v2", kept.ensure().getOrNull())
        assertEquals(2, calls)
    }

    @Test
    fun simultaneousUsersShareOneRequest() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = KeptData<String> { calls++; gate.await(); AppResult.Success("x") }
        val all = List(4) { async { slow.ensure().getOrNull() } }
        runCurrent()
        gate.complete(Unit)
        assertEquals(List(4) { "x" }, all.awaitAll())
        assertEquals(1, calls)
    }

    @Test
    fun failedRefreshKeepsTheOldValue() = runTest {
        kept.ensure()
        next = AppResult.Failure(AppError.Validation("no"))
        kept.refresh()
        assertEquals("v1", kept.current)
    }

    @Test
    fun expiredIsStillShownButLoadedAgain() = runTest {
        kept.ensure()
        kept.expire()
        assertEquals("v1", kept.current)
        assertEquals("v2", kept.ensure().getOrNull())
        assertEquals("v2", kept.ensure().getOrNull())
    }

    @Test
    fun anotherAccountStartsEmptyAndLateResultIsDropped() = runTest {
        kept.ensure()
        key = "b"
        assertNull(kept.current)
        val gate = CompletableDeferred<Unit>()
        val slow = KeptData({ key }) { gate.await(); AppResult.Success("b 的") }
        val late = async { slow.refresh() }
        runCurrent()
        key = "c"
        gate.complete(Unit)
        late.await()
        assertNull(slow.current)
    }

    @Test
    fun clearBeatsARequestAlreadyOnTheWay() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = KeptData<String> { gate.await(); AppResult.Success("旧的") }
        val late = async { slow.refresh() }
        runCurrent()
        slow.clear()
        gate.complete(Unit)
        late.await()
        assertNull(slow.current)
    }

    @Test
    fun freshenOnlyRequestsWhenTheDataIsOld() = runTest {
        val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
        val kept = KeptData({ key }, clock) { calls++; next ?: AppResult.Success("v$calls") }
        assertEquals("v1", kept.freshen(60_000).getOrNull())
        clock.advanceMillis(59_999)
        assertEquals("v1", kept.freshen(60_000).getOrNull())
        assertEquals(1, calls)
        clock.advanceMillis(1)
        assertEquals("v2", kept.freshen(60_000).getOrNull())
        // 失败了还显示原来的，下次再试
        clock.advanceMillis(60_000)
        next = AppResult.Failure(AppError.Validation("no"))
        kept.freshen(60_000)
        assertEquals("v2", kept.current)
        next = null
        kept.freshen(60_000)
        assertEquals("v4", kept.current)
        clock.advanceMillis(-500_000)
        assertEquals("v5", kept.freshen(60_000).getOrNull(), "时间被往回调过，不能一直当成新的")
    }

    @Test
    fun simultaneousFreshenSharesOneRequest() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = KeptData<String> { calls++; gate.await(); AppResult.Success("x") }
        val all = List(3) { async { slow.freshen(60_000).getOrNull() } }
        runCurrent()
        gate.complete(Unit)
        assertEquals(List(3) { "x" }, all.awaitAll())
        assertEquals(1, calls)
    }
}
