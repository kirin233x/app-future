package com.carai.app.core

import com.carai.app.core.paging.ListAnchor
import com.carai.app.core.paging.PageSource
import com.carai.app.core.paging.Paginator
import com.carai.app.core.paging.comeBack
import com.carai.app.core.paging.locate
import com.carai.app.core.recent.PageRestore
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.time.FixedClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant

class PageRestoreTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private var user: String? = "u1"
    private val accounts = AccountStores(InMemoryKeyValueStoreFactory()::open) { user }
    private fun process() = PageRestore(accounts, clock)

    private fun leave() = process().run { put("tab", "mall"); save() }

    @Test
    fun comesBackAfterTheProcessWasKilled() {
        leave()
        val next = process()
        assertEquals("mall", next.take("tab"))
        assertNull(next.take("tab"), "只恢复一次")
        // 恢复之后还没切过后台就崩溃：不会再恢复到同一个地方
        assertNull(process().take("tab"))
    }

    @Test
    fun savesWhenTheAppGoesToTheBackground() {
        val core = CoreGraph.forTest()
        core.restore.put("tab", "mall")
        core.lifecycle.update(foreground = false)
        assertEquals("mall", PageRestore(core.accounts, core.clock).take("tab"))
    }

    @Test
    fun valuesThatWereNotSavedInTheBackgroundAreLost() {
        process().put("tab", "mall")
        assertNull(process().take("tab"))
    }

    @Test
    fun expiresAndFollowsTheAccount() {
        leave()
        clock.advanceMillis(PageRestore.MAX_AWAY_MS + 1)
        assertNull(process().take("tab"))

        leave()
        user = "u2"
        assertNull(process().take("tab"), "换了账号")

        user = null
        leave()
        assertEquals("mall", process().take("tab"), "没登录也能恢复")
    }

    @Test
    fun switchingAccountForgetsWhatWasSeen() {
        val r = process()
        r.put("tab", "mall")
        user = "u2"
        r.recreate()
        assertNull(r.take("tab"))
        r.save()
        assertNull(process().take("tab"))
    }

    @Test
    fun aRecreatedPageUsesTheLatestValues() {
        val r = process()
        r.put("tab", "mall")
        r.put("tab", "car")
        assertNull(r.take("tab"), "普通重新打开不受影响")
        r.recreate()
        assertEquals("car", r.take("tab"))
    }

    @Test
    fun anchorFindsTheNearestPostLeft() {
        val ids = (0..30).map { "p$it" }
        val a = ListAnchor.decode(ListAnchor.of(ids, 12, 40)!!.encode())!!
        assertEquals(12 to 40, a.locate(ids))
        // 前面插入了新内容：位置跟着内容走
        assertEquals(14 to 40, a.locate(listOf("n1", "n2") + ids))
        assertEquals("p13", (ids - "p12").let { it[a.locate(it)!!.first] })
        assertEquals("p11", (ids - setOf("p12", "p13")).let { it[a.locate(it)!!.first] })
        assertNull(a.locate(listOf("x", "y")))
        assertNull(ListAnchor.of(emptyList(), 0, 0))
        assertNull(ListAnchor.decode("{broken"))
    }

    @Test
    fun knowsWhenLoadingMoreIsPointless() {
        val ids = (0..30).map { "p$it" }
        val a = ListAnchor.of(ids, 12, 0)!!
        assertTrue(!a.passed(ids.take(10)))
        assertTrue(a.passed(ids.take(13)))
        assertTrue(a.passed(ids.take(20) - "p12"))
    }

    @Test
    fun sameSpotWhenTheHeightChanges() {
        val a = ListAnchor("p1", offset = 200, size = 400)
        assertEquals(100, a.offsetFor(200))
        assertEquals(200, a.offsetFor(403), "差几个像素是排版误差")
        assertEquals(200, a.offsetFor(0), "还没量出来")
        assertEquals(40, ListAnchor("p1", 40).offsetFor(200), "旧版本存的没有高度")
    }

    /** 换到内容不完全一样、还没加载到的列表里找 */
    @Test
    fun findsThePlaceAcrossPages() = runTest {
        val all = (0..200).map { "p$it" }
        var requests = 0
        fun TestScope.list(items: List<String>) = Paginator(backgroundScope, 20, { it }, PageSource.byPageNumber { page, size ->
            requests++
            AppResult.Success(items.drop((page - 1) * size).take(size))
        }).also { it.refresh(); runCurrent(); requests = 0 }

        val a = ListAnchor.of(all, 37, 50, 400)!!
        assertEquals(37 to 50, list(all).locate(a, { it }))
        assertEquals(1, requests, "第二页就有，不多加载")
        val without = all - "p37"
        assertEquals("p38", without[list(without).locate(a, { it })!!.first], "这份列表里没有这一条，按原来的顺序找下一条")
        val far = list(all)
        assertNull(far.locate(ListAnchor.of(all, 180, 0)!!, { it }), "太远了就从头开始")
        assertEquals(5, requests, "最多再加载 5 页")
        val short = all.take(30)
        assertEquals("p29", short[list(short).locate(a, { it })!!.first], "加载完了也没有，停在最近的")
    }

    /** 回到原来位置的过程：[moves] 是列表被滚到了哪里 */
    private fun coming(block: suspend TestScope.(list: Paginator<String>, start: (touched: suspend () -> Unit) -> Job, moves: List<String>) -> Unit) = runTest {
        val all = (0..100).map { "p$it" }
        val list = Paginator(backgroundScope, 20, { it }, PageSource.byPageNumber { page, size ->
            delay(1_000)
            AppResult.Success(all.drop((page - 1) * size).take(size))
        })
        list.refresh()
        val moves = mutableListOf<String>()
        block(list, { touched -> backgroundScope.launch { list.comeBack(ListAnchor.of(all, 37, 5)!!, { it }, touched) { i, offset -> moves += "${list.state.value.items[i]}+$offset" } } }, moves)
    }

    @Test
    fun comesBackOnceTheRightPageIsLoaded() = coming { _, start, moves ->
        val job = start { awaitCancellation() }
        advanceTimeBy(1_900)
        assertTrue(moves.isEmpty())
        advanceTimeBy(200)
        assertEquals(listOf("p37+5"), moves)
        assertTrue(job.isCompleted)
    }

    /** 换排版的时候正在刷新：先用手上的内容回去；新内容只有第一页，再加载到那一条 */
    @Test
    fun comesBackAgainAfterARefresh() = coming { list, start, moves ->
        advanceTimeBy(1_100); list.loadMore(); advanceTimeBy(1_100)
        list.refresh()
        start { awaitCancellation() }
        runCurrent()
        assertEquals(listOf("p37+5"), moves, "不用等刷新完")
        advanceTimeBy(2_100)
        assertEquals(listOf("p37+5", "p37+5"), moves)
    }

    @Test
    fun stopsWhenTheUserScrolls() = coming { list, start, moves ->
        val job = start { delay(1_500) }
        advanceTimeBy(5_000)
        assertTrue(moves.isEmpty(), "等第二页的时候用户自己滑了，不能再把页面拉走：$moves")
        assertTrue(job.isCompleted)
        assertEquals(40, list.state.value.items.size, "也不再往下加载")
    }
}
