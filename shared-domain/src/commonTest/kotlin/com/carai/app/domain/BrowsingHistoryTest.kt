package com.carai.app.domain

import com.carai.app.domain.mall.record
import com.carai.app.domain.community.record
import com.carai.app.core.CoreGraph
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.user.BrowsingHistory
import com.carai.app.domain.contract.ViewedKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrowsingHistoryTest {
    private val core = CoreGraph.forTest()
    private val g = AppGraph(core, AppConfig(useMockApi = true))

    @Test
    fun newestFirstWithoutDuplicates() = runTest {
        val post = g.community.communityRepository.post("recommend-1").getOrNull()!!
        val product = g.mall.mallRepository.product("p1").getOrNull()!!
        g.user.browsing.record(post)
        g.user.browsing.record(product)
        g.user.browsing.record(post)
        g.user.browsing.record(post.copy(id = "own", mine = true))
        assertEquals(listOf(ViewedKind.POST to post.id, ViewedKind.PRODUCT to product.id), g.user.browsing.items.value.map { it.kind to it.id })
        // 重新打开 App 后还在
        assertEquals(g.user.browsing.items.value, BrowsingHistory(core.accounts, core.clock, g.sessionManager).items.value)
        g.user.browsing.remove(g.user.browsing.items.value.first())
        assertEquals(listOf(product.id), g.user.browsing.items.value.map { it.id })
        g.user.browsing.clear()
        assertTrue(g.user.browsing.items.value.isEmpty())
    }

    @Test
    fun keepsOnlyTheLatest() = runTest {
        val product = g.mall.mallRepository.product("p1").getOrNull()!!
        repeat(BrowsingHistory.MAX + 5) { g.user.browsing.record(product.copy(id = "x$it")) }
        assertEquals(BrowsingHistory.MAX, g.user.browsing.items.value.size)
        assertEquals("x${BrowsingHistory.MAX + 4}", g.user.browsing.items.value.first().id)
    }

    @Test
    fun accountsDoNotSeeEachOther() = runTest {
        g.user.browsing.record(g.mall.mallRepository.product("p1").getOrNull()!!)
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertTrue(g.user.browsing.items.value.isEmpty())
        g.user.browsing.record(g.mall.mallRepository.product("p2").getOrNull()!!)
        g.logout()
        assertEquals(listOf("p1"), g.user.browsing.items.value.map { it.id })
    }
}
