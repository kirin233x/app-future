package com.carai.app.core

import com.carai.app.core.recent.ListAnchor
import com.carai.app.core.recent.PageRestore
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.storage.KvIds
import com.carai.app.core.time.FixedClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.Instant

class PageRestoreTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val kv = InMemoryKeyValueStore()
    private var user: String? = "u1"
    private fun process() = PageRestore(kv, clock) { user }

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
        assertEquals("mall", PageRestore(core.kv(KvIds.RECENT), core.clock) { core.currentUserId() }.take("tab"))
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
}
