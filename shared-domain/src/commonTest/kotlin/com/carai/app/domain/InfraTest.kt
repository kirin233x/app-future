package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.router.GuardPages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 横切能力在业务里的接线：离线、语言、崩溃 */
@OptIn(ExperimentalCoroutinesApi::class)
class InfraTest {
    private val engine = MockHttpEngine()
    private fun graph(mock: Boolean = true) =
        AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(useMockApi = mock)).apply { onAppStart(GuardPages("login", "agreement", "bind")) }

    @AfterTest
    fun resetLanguage() = CoreGraph.forTest().i18n.select(AppLanguage.ZH_HANS)

    @Test
    fun feedIsReadableOfflineAndClearedOnLogout() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val online = g.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 5).getOrNull()!!
        assertNull(g.community.communityRepository.feedStaleSince.value)
        g.core.network.simulateOffline(true)
        assertEquals(online, g.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 5).getOrNull())
        assertNotNull(g.community.communityRepository.feedStaleSince.value)
        // 没看过的频道离线时仍是失败
        assertIs<AppResult.Failure>(g.community.communityRepository.feed(FeedChannel.NEWS, null, 5))
        g.logout()
        assertIs<AppResult.Failure>(g.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 5))
    }

    @Test
    fun offlineLikeIsSubmittedAfterReconnect() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val post = g.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 1).getOrNull()!!.items.single()
        val events = mutableListOf<PostChanged>()
        backgroundScope.launch { g.core.events.all.collect { (it as? PostChanged)?.let(events::add) } }
        g.core.offline.start(backgroundScope)
        runCurrent()
        g.community.communityRepository.post(post.id)
        g.core.network.simulateOffline(true)
        val liked = g.community.toggleLike(post).getOrNull()!!
        assertEquals(!post.liked, liked.liked)
        // 退出再进详情读到的是旧缓存，仍要显示刚才的点赞
        val reopened = g.community.communityRepository.post(post.id).getOrNull()!!
        assertEquals(liked.liked to liked.likes, reopened.liked to reopened.likes)
        // 再点一次：取消，合并成一条
        val undone = g.community.toggleLike(liked).getOrNull()!!
        assertEquals(post, undone)
        g.community.toggleLike(undone)
        assertEquals(1, g.core.offline.tasks.value.size)
        g.core.network.simulateOffline(false)
        advanceUntilIdle()
        kotlinx.coroutines.delay(5_000)
        assertTrue(g.core.offline.tasks.value.isEmpty())
        assertEquals(!post.liked, g.community.communityRepository.post(post.id).getOrNull()!!.liked)
        assertEquals(4, events.size)
    }

    @Test
    fun requestsCarryLanguageAndCrashUploadWaitsForConsent() = runTest {
        engine.on(HttpMethod.POST, "/client/crashes") { MockHttpEngine.json(200, "{}") }
        val g = graph(mock = false)
        g.core.i18n.select(AppLanguage.EN)
        g.core.crash.report(IllegalStateException("x"))
        assertEquals(0, g.core.crash.flush())
        assertTrue(engine.requests.isEmpty())
        g.agreements.accept(Agreements.PRIVACY)
        assertEquals(1, g.core.crash.flush())
        val req = engine.requests.single()
        assertEquals("en,zh-Hans;q=0.8", req.headers["Accept-Language"])
        assertTrue("prod" in req.body!!.decodeToString())
        g.agreements.revoke(Agreements.PRIVACY)
        g.core.crash.report(RuntimeException("y"))
        assertEquals(0, g.core.crash.flush())
    }
}
