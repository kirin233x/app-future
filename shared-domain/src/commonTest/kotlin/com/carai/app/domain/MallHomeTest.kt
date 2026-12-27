package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.isCircuitOpen
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.mall.MallHome
import com.carai.app.domain.support.FaultyBackend
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 运营内容出问题时只影响自己，商品照常能看 */
class MallHomeTest {
    private val backend = FaultyBackend()
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))
    private val repo = graph.mall.mallRepository

    private suspend fun home(): AppResult<MallHome> = repo.home().last()

    @Test
    fun oneBadItemOnlyHidesItself() = runTest {
        backend.reply("GET /mall/home", 200, """{"code":0,"data":{"banners":[{"imageUrl":"https://a/1.png"},{"title":"没有图"},3],"categories":null,"notice":{"text":"x"}}}""")
        val h = home().getOrNull()!!
        assertEquals(listOf("https://a/1.png"), h.banners.map { it.imageUrl })
        assertTrue(h.categories.isEmpty() && h.notice.isEmpty())
    }

    @Test
    fun repeatedFailuresHideTheHeaderButNotTheProducts() = runTest {
        backend.reply("GET /mall/home", 503)
        repeat(3) { assertFalse(home().errorOrNull()!!.isCircuitOpen, "先给用户重试的机会") }
        val sent = backend.requests.size
        assertTrue(home().errorOrNull()!!.isCircuitOpen)
        assertEquals(sent, backend.requests.size, "停用期间不再请求")
        assertTrue(repo.products(null, null, 20).getOrNull()!!.items.isNotEmpty())
        assertEquals(setOf("mall_home"), graph.core.breakers.states.keys)
    }
}
