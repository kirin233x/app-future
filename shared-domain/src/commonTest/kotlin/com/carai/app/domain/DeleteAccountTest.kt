package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionStore
import com.carai.app.domain.session.User
import com.carai.app.domain.verify.VerifyTicket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 注销账号时清理哪些数据：账号的一定清，手机的看有没有别人在用 */
class DeleteAccountTest {
    /** 不为空时，写请求停在这里 */
    private var gate: CompletableDeferred<Unit>? = null
    private val mock = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                if (request.method != HttpMethod.GET) gate?.await()
                return mock.execute(request)
            }
        }),
        AppConfig(useMockApi = false),
    )

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { block() }

    private fun signIn(id: String) = graph.sessionManager.login(Session("mock-token-$id", user = User(id, id)))

    /** 注销请求已经发出去，调用返回的函数才有结果 */
    private fun TestScope.deleteLater(): suspend () -> AppResult<Unit> {
        val g = CompletableDeferred<Unit>().also { gate = it }
        val running = async { graph.deleteAccount(VerifyTicket("ticket-1")) }
        return { g.complete(Unit); gate = null; running.await() }
    }

    /** 注销的结果回来时已经是别人在用这台手机：只清旧账号自己的，别人的登录、搜索历史、登录手机号都不动 */
    @Test
    fun deletionLeavesTheNextAccountAlone() = test {
        signIn("u1")
        graph.core.drafts.save("post", PostDraft("旧账号"), PostDraft.serializer())
        val deleting = deleteLater()
        signIn("u2")
        graph.core.drafts.save("post", PostDraft("新账号"), PostDraft.serializer())
        graph.settings.lastPhone = "13900000000"
        graph.searchHistory("mall").add("脚垫")
        assertNull(deleting().errorOrNull())
        assertEquals("u2", graph.sessionManager.current?.user?.id)
        assertNotNull(graph.core.drafts.load("post", PostDraft.serializer()))
        assertEquals("13900000000", graph.settings.lastPhone)
        assertEquals(listOf("脚垫"), graph.searchHistory("mall").items.value)
        signIn("u1")
        assertNull(graph.core.drafts.load("post", PostDraft.serializer()))
    }

    /** 等结果时用户自己退出了，没有别人登录：手机上的也要清 */
    @Test
    fun deletionClearsDeviceDataWhenNobodyIsSignedIn() = test {
        signIn("u1")
        graph.settings.lastPhone = "13812345678"
        val deleting = deleteLater()
        graph.logout()
        assertNull(deleting().errorOrNull())
        assertNull(graph.settings.lastPhone)
    }

    /** 等结果时同一个账号又登录了一次：账号已经没有了，这次登录也要退出 */
    @Test
    fun deletionEndsEveryLoginOfTheAccount() = test {
        signIn("u1")
        val deleting = deleteLater()
        signIn("u1")
        assertNull(deleting().errorOrNull())
        assertNull(graph.sessionManager.state.value)
    }

    /** 一条线程退出旧账号，另一条同时登录新账号：不管谁先谁后，新账号都在 */
    @Test
    fun signingInWhileTheOldAccountIsSignedOut() = test {
        repeat(300) {
            val sessions = SessionManager(SessionStore(InMemorySecureStore(), InMemoryKeyValueStore()), SystemClock)
            sessions.login(Session("t1", user = User("u1", "u1")))
            withContext(Dispatchers.Default) {
                launch { sessions.logoutAccount("u1") }
                launch { sessions.login(Session("t2", user = User("u2", "u2"))) }
            }
            assertEquals("u2", sessions.current?.user?.id)
            assertFalse(sessions.logoutAccount("u1"))
            assertEquals("u2", sessions.current?.user?.id)
        }
    }

    /** 账号 id 长什么样由服务端定：不能因为和某个键重名就删到别人的，也不能因为带了符号就漏删 */
    @Test
    fun deletionDoesNotDependOnWhatTheIdLooksLike() = test {
        signIn("u9")
        graph.core.drafts.save("post", PostDraft("别人的"), PostDraft.serializer())
        for (id in listOf("post", "prefs", "u.1", "a@b:c")) {
            signIn(id)
            graph.core.drafts.save("post", PostDraft("草稿"), PostDraft.serializer())
            graph.user.browsing.record(ViewedItem(ViewedKind.POST, "p1", "帖子"))
            assertNull(graph.deleteAccount(VerifyTicket("ticket-1")).errorOrNull())
            signIn(id)
            assertNull(graph.core.drafts.load("post", PostDraft.serializer()), id)
            assertTrue(graph.user.browsing.items.value.isEmpty(), id)
        }
        signIn("u9")
        assertNotNull(graph.core.drafts.load("post", PostDraft.serializer()))
    }

    /** 协议、选中的车、看过的引导也属于账号，重新注册的人不能接着用 */
    @Test
    fun deletionClearsAgreementsAndTheSelectedVehicle() = test {
        signIn("u1")
        graph.vehicles.refresh()
        graph.vehicles.select(graph.vehicles.garage.value.vehicles.first().vin)
        graph.agreements.accept(Agreements.PRIVACY)
        graph.agreements.accept(Agreements.CAR_CONTROL)
        graph.core.seen.mark("guide.car")
        assertNull(graph.deleteAccount(VerifyTicket("ticket-1")).errorOrNull())
        assertTrue(graph.agreements.isAccepted(Agreements.PRIVACY), "隐私协议按设备记录")
        signIn("u1")
        assertFalse(graph.agreements.isAccepted(Agreements.CAR_CONTROL))
        assertTrue(graph.core.seen.isNew("guide.car"))
        graph.vehicles.refresh()
        assertNull(graph.vehicles.garage.value.currentVin, "不能还记着车架号")
    }
}
