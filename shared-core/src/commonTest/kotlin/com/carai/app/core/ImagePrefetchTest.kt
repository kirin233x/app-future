package com.carai.app.core

import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.perf.ImagePrefetch
import com.carai.app.core.perf.PrefetchDirection
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.time.FixedClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.Instant

class ImagePrefetchTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val network = NetworkMonitor()
    private val memory = MutableStateFlow(MemoryLevel.NORMAL)
    private val reports = mutableListOf<Triple<Int, Int, Int>>()
    private val prefetch = ImagePrefetch(network, memory, clock) { l, u, f -> reports += Triple(l, u, f) }

    private fun urls(vararg n: Int) = n.map { "https://img/$it" }
    private fun running() = prefetch.running.value.map { it.url.substringAfterLast('/').toInt() }
    private fun finish(n: Int, ok: Boolean = true) = prefetch.done(prefetch.running.value.first { it.url == "https://img/$n" }, ok)

    @Test
    fun imagesOnScreenGoFirst() {
        prefetch.visibleStarted()
        prefetch.visibleStarted()
        prefetch.want("feed", urls(1, 2, 3))
        assertEquals(emptyList(), running())
        prefetch.visibleFinished("https://img/90", ok = true)
        assertEquals(emptyList(), running())
        prefetch.visibleFinished("https://img/91", ok = false)
        assertEquals(listOf(1, 2), running(), "同时最多两张")
        finish(1)
        assertEquals(listOf(2, 3), running())
    }

    @Test
    fun scrollingBackDropsWhatIsNoLongerWanted() {
        prefetch.want("feed", urls(1, 2, 3, 4))
        prefetch.want("feed", urls(2, 5))
        assertEquals(listOf(2, 5), running())
        prefetch.want("feed", emptyList())
        assertEquals(emptyList(), running())
    }

    @Test
    fun theSameImageIsLoadedOnce() {
        prefetch.want("feed", urls(1, 1))
        prefetch.want("mall", urls(1, 2))
        assertEquals(listOf(1, 2), running())
        finish(1); finish(2)
        prefetch.want("feed", urls(1, 2))
        prefetch.visibleStarted()
        prefetch.visibleFinished("https://img/7", ok = true)
        prefetch.want("mall", urls(7) + "file:///a.jpg")
        assertEquals(emptyList(), running(), "下过的、显示过的、本地的都不用下")
        prefetch.forget()
        prefetch.want("mall", urls(7))
        assertEquals(listOf(7), running(), "用户清了图片缓存")
    }

    /** 换账号后列表换了一份：旧的取消，旧的结果晚到也不影响新的 */
    @Test
    fun anotherAccountStartsOver() {
        prefetch.want("a", urls(1, 2, 3))
        val old = prefetch.running.value.first()
        prefetch.want("a", emptyList())
        prefetch.want("b", urls(4, 5))
        prefetch.done(old, ok = false)
        assertEquals(listOf(4, 5), running())
    }

    @Test
    fun stopsWhenOfflineOrShortOfMemory() {
        prefetch.want("feed", urls(1, 2, 3))
        network.update(NetworkType.NONE)
        prefetch.want("feed", urls(1, 2, 3))
        assertEquals(emptyList(), running())
        network.update(NetworkType.WIFI)
        memory.value = MemoryLevel.CRITICAL
        prefetch.want("feed", urls(1, 2, 3))
        assertEquals(emptyList(), running())
        memory.value = MemoryLevel.NORMAL
        prefetch.want("feed", urls(1, 2, 3))
        assertEquals(listOf(1, 2), running())
    }

    @Test
    fun aSlowNetworkGetsABreak() {
        prefetch.want("feed", urls(1, 2, 3))
        clock.advanceMillis(ImagePrefetch.SLOW_MS + 1L)
        finish(1)
        prefetch.want("feed", urls(2, 3, 4))
        assertEquals(listOf(2), running(), "已经开始的继续，不开始新的")
        clock.advanceMillis(ImagePrefetch.HOLD_MS.toLong())
        prefetch.want("feed", urls(2, 3, 4))
        assertEquals(listOf(2, 3), running())
    }

    @Test
    fun allListsShareOneBudget() {
        network.update(NetworkType.CELLULAR)
        var n = 0
        fun drain() { while (running().isNotEmpty()) { finish(running().first()); n++ } }
        prefetch.want("feed", urls(*(1..20).toList().toIntArray())); drain()
        prefetch.want("mall", urls(*(21..60).toList().toIntArray())); drain()
        assertEquals(ImagePrefetch.PER_MINUTE / 2, n)
        clock.advanceMillis(60_000)
        prefetch.want("mall", urls(70))
        assertEquals(listOf(70), running())
    }

    @Test
    fun reportsHowManyWereUseful() {
        prefetch.want("feed", urls(*(1..40).toList().toIntArray()))
        repeat(5) { finish(running().first()) }
        repeat(3) { prefetch.visibleStarted(); prefetch.visibleFinished("https://img/${it + 1}", ok = true) }
        prefetch.visibleStarted(); prefetch.visibleFinished("https://img/1", ok = true)
        repeat(25) { finish(running().first()) }
        assertEquals(listOf(Triple(30, 3, 0)), reports)
    }

    @Test
    fun scrollingBackAsksForNothing() {
        val d = PrefetchDirection()
        assertEquals(4..7, d.ahead(0..3))
        assertEquals(18..25, d.ahead(10..17))
        assertTrue(d.ahead(9..17).isEmpty(), "顶部先露出一张，底部还没变")
        assertTrue(d.ahead(9..17).isEmpty(), "又加载了一页，还是在往回滑")
        assertTrue(d.ahead(5..12).isEmpty())
        assertEquals(14..21, d.ahead(6..13), "重新往下滑")
        assertTrue(d.ahead(IntRange.EMPTY).isEmpty())
    }
}
