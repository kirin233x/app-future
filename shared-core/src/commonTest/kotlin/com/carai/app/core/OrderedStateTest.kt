package com.carai.app.core

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.net.OrderedState
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OrderedStateTest {
    @Test
    fun laterRequestWins() {
        val s = OrderedState("")
        val old = s.start()
        val new = s.start()
        assertTrue(s.commit("a", new) { "新" })
        assertFalse(s.commit("a", old) { "旧" })
        assertTrue(s.commit("b", old) { it + "b" }, "不同的数据互不影响")
        assertEquals("新b", s.value)
    }

    /** 判断过了、还没写进去的时候，另一次先写了：就算内容改回一样的，也不能让旧的写进去 */
    @Test
    fun nothingCanSlipInBetweenCheckAndWrite() {
        val s = OrderedState("原来")
        val old = s.start()
        var interrupted = false
        val written = s.commit("a", old) {
            if (!interrupted) { interrupted = true; s.commit("a", s.start()) { "原来" } }
            "旧"
        }
        assertFalse(written)
        assertEquals("原来", s.value)
    }

    @Test
    fun localEditsCancelRequestsButViewChangesDoNot() {
        val s = OrderedState(0)
        val refresh = s.start()
        assertTrue(s.update { it + 1 })
        assertTrue(s.commit("n", refresh) { 10 })
        val next = s.start()
        assertTrue(s.edit("n") { it + 1 })
        assertFalse(s.commit("n", next) { 0 })
        assertFalse(s.edit("n") { null })
        assertEquals(11, s.value)
    }

    @Test
    fun manyThreadsKeepEveryEditAndTheLastRequest() = runTest {
        val s = OrderedState(emptyMap<String, Long>())
        val saved = OrderedState(0)
        withContext(Dispatchers.Default) {
            List(8) { t ->
                async {
                    repeat(2_000) { i ->
                        val ticket = s.start()
                        s.commit("r", ticket) { it + ("r" to ticket) }
                        s.edit("e$t") { it + ("e$t" to i.toLong()) }
                        s.settled({ m -> m["r"] }) { v -> saved.update { v.toInt() } }
                    }
                }
            }.awaitAll()
        }
        assertEquals(8 * 1_999L, (0 until 8).sumOf { s.value.getValue("e$it") }, "本地改动一次都不能丢")
        assertEquals(s.value["r"], saved.value.toLong(), "写到别处的最后一定是最新的")
    }

    @Test
    fun viewOnlyEmitsWhenItsPartChanges() = runTest {
        val s = OrderedState(1 to "a")
        val view = s.view { it.second }
        val seen = mutableListOf<String>()
        val job = launch { view.take(2).toList(seen) }
        runCurrent()
        s.update { 2 to it.second }; runCurrent()
        s.update { it.first to "b" }; runCurrent()
        job.join()
        assertEquals(listOf("a", "b"), seen)
        assertEquals("b", view.value)
    }

    @Test
    fun cacheIsNotLeftBehindForAnotherUser() {
        var user = "u1"
        val kv = InMemoryKeyValueStore()
        val cache = CacheStore(kv, FixedClock(Instant.fromEpochMilliseconds(0)), userId = { user }).namespace("n", perUser = true)
        cache.putIf("k", 1, Int.serializer()) { true }
        assertEquals(1, cache.getEntry("k", Int.serializer())?.value)
        var checks = 0
        // 写之前还有效，写完时已经换了账号
        cache.putIf("late", 2, Int.serializer()) { (checks++ == 0).also { if (!it) user = "u2" } }
        assertTrue(kv.keys().none { "late" in it })
    }
}
