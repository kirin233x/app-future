package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 操作途中换了账号：结果不能通知到、也不能排进另一个账号 */
class AccountIsolationTest {
    /** 不为空时，写请求停在这里；[broken] 时放行后按断网处理 */
    private var gate: CompletableDeferred<Unit>? = null
    private var broken = false
    private val mock = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = if (request.method == HttpMethod.GET) mock.execute(request) else {
                gate?.await()
                if (broken) MockHttpEngine.networkError() else mock.execute(request)
            }
        }),
        AppConfig(useMockApi = false),
    )
    private val events = mutableListOf<Any>()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        backgroundScope.launch { graph.core.events.all.collect { events += it } }
        block()
    }

    private fun signIn(id: String) = graph.sessionManager.login(Session("mock-token-$id", user = User(id, id)))

    /** [action] 的请求发出去以后换成 u2，再放行 */
    private suspend fun <T> TestScope.switchDuring(action: suspend () -> AppResult<T>): AppResult<T> {
        val g = CompletableDeferred<Unit>().also { gate = it }
        val running = async { action() }
        signIn("u2")
        g.complete(Unit)
        gate = null
        return running.await()
    }

    @Test
    fun resultsAreNotAnnouncedToAnotherAccount() = test {
        signIn("u1")
        val post = graph.community.communityRepository.post("recommend-1").getOrNull()!!
        val product = graph.mall.mallRepository.product("p1").getOrNull()!!
        val actions = listOf<suspend () -> AppResult<*>>(
            { graph.community.toggleLike(post) }, { graph.community.toggleFavorite(post) }, { graph.community.addComment(post, "好") },
            { graph.community.createPost(PostDraft("新帖子")) }, { graph.mall.toggleProductFavorite(product) },
        )
        actions.forEachIndexed { i, action ->
            signIn("u1")
            assertIs<AppError.Unauthorized>(switchDuring { action() }.errorOrNull(), "$i")
        }
        assertEquals(emptyList(), events)
        // 没换账号时照常通知
        assertTrue(actions.first()() is AppResult.Success)
        assertEquals(1, events.size)
    }

    /** 断网的结果回来时已经换了账号：不能把旧账号的点赞排进新账号的队列 */
    @Test
    fun offlineLikeStaysOutOfTheNewAccountsQueue() = test {
        signIn("u1")
        val post = graph.community.communityRepository.post("recommend-1").getOrNull()!!
        broken = true
        switchDuring { graph.community.toggleLike(post) }
        assertEquals(emptyList(), graph.core.offline.tasks.value)
    }
}
