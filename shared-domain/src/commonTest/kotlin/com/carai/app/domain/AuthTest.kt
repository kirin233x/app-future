package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.KvIds
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind
import com.carai.app.domain.upload.UploadScene
import com.carai.app.domain.verify.SensitiveAction
import com.carai.app.domain.verify.VerifyTicket
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class AuthTest {
    private fun AppGraph.notificationSettings() = message.notificationSettings
    private val kvFactory = InMemoryKeyValueStoreFactory()
    private val secure = InMemorySecureStore()
    private val clock = FixedClock(Instant.parse("2026-12-10T00:00:00Z"))
    private fun graph() = AppGraph(CoreGraph.forTest(kvFactory = kvFactory, clock = clock, httpEngine = MockHttpEngine(), secureStore = secure), AppConfig(useMockApi = true))

    @Test
    fun loginPersistsSessionAndInjectsToken() = runTest {
        val g = graph()
        assertIs<AppError.Validation>(g.login("123", MockApi.MOCK_SMS_CODE).errorOrNull())
        assertIs<AppError.Business>(g.login("13812345678", "000000").errorOrNull())
        assertFalse(g.sessionManager.isLoggedIn)

        assertTrue(g.login("13812345678", MockApi.MOCK_SMS_CODE) is AppResult.Success)
        assertEquals("u_5678", g.sessionManager.state.value?.user?.id)

        // 新进程：从 KV 恢复
        val g2 = graph()
        assertTrue(g2.sessionManager.isLoggedIn)
        assertEquals("车主", (g2.authRepository.profile() as AppResult.Success).value.nickname)

        // 过期
        clock.advanceMillis(8L * 24 * 3600 * 1000)
        assertFalse(g2.sessionManager.isLoggedIn)
        assertNull(graph().sessionManager.state.value)
    }

    @Test
    fun loginCodeCanBeSent() = runTest {
        assertNull(graph().sendSmsCode("13812345678").errorOrNull())
    }

    @Test
    fun deletingTheAccountClearsItsLocalDataOnlyAfterSuccess() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val uid = g.sessionManager.current!!.user.id
        g.settings.lastPhone = "13812345678"
        g.core.drafts.save("post", PostDraft("草稿"), PostDraft.serializer())
        g.searchHistory("mall").add("脚垫")
        g.user.browsing.record(ViewedItem(ViewedKind.POST, "p1", "帖子"))
        g.notificationSettings().block(MessageSender("a1", "某人"))
        backgroundScope.launch { g.uploads.upload("post-1", "a.jpg", UploadScene.POST) }
        testScheduler.runCurrent()
        g.core.accounts.of(uid + "9").putString("draft.post", "别人的")
        assertTrue(g.uploads.tasks.value.isNotEmpty())

        assertNotNull(g.deleteAccount(VerifyTicket("")).errorOrNull())
        assertTrue(g.sessionManager.isLoggedIn && g.core.drafts.load("post", PostDraft.serializer()) != null, "失败时不能清数据")

        val v = g.verifier.start(SensitiveAction.DELETE_ACCOUNT).getOrNull()!!
        assertNull(g.deleteAccount(g.verifier.bySms(v, MockApi.MOCK_SMS_CODE).getOrNull()!!).errorOrNull())
        assertFalse(g.sessionManager.isLoggedIn)
        assertNull(g.settings.lastPhone)
        assertTrue(g.searchHistory("mall").items.value.isEmpty() && g.core.offline.tasks.value.isEmpty() && g.uploads.tasks.value.isEmpty())
        assertEquals(emptySet(), g.core.accounts.of(uid).keys())
        assertEquals("别人的", g.core.accounts.of(uid + "9").getString("draft.post"))
        val shared = listOf(KvIds.DEFAULT, KvIds.RECENT, KvIds.SETTINGS, KvIds.OFFLINE).map(g.core::kv)
        assertTrue(shared.none { kv -> kv.keys().any { uid in it || uid in kv.getString(it).orEmpty() } }, "按设备存的里面不能有这个账号的痕迹")
        // 同一个手机号重新注册，看不到以前的数据
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertNull(g.core.drafts.load("post", PostDraft.serializer()))
        assertTrue(g.user.browsing.items.value.isEmpty() && g.notificationSettings().prefs.value.blockedSenders.isEmpty())
    }

    /** 等服务端结果时换了账号：新账号不能被退出 */
    @Test
    fun deletingDoesNotSignOutAnAccountThatSignedInMeanwhile() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val deleting = async { g.deleteAccount(VerifyTicket("ticket-1")) }
        testScheduler.runCurrent()
        g.sessionManager.login(Session("mock-token-2", user = User("u2", "u2")))
        g.core.drafts.save("post", PostDraft("新账号"), PostDraft.serializer())
        assertNull(deleting.await().errorOrNull())
        assertEquals("u2", g.sessionManager.current?.user?.id)
        assertNotNull(g.core.drafts.load("post", PostDraft.serializer()))
    }

    @Test
    fun unauthorizedLogsOut() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.json(401, "{}") }
        val client = com.carai.app.core.net.HttpClient(engine, interceptors = listOf(com.carai.app.domain.auth.AuthInterceptor(g.sessionManager, clock)))
        assertIs<AppError.Unauthorized>(client.get<String>("https://x/any").errorOrNull())
        assertFalse(g.sessionManager.isLoggedIn)
        assertEquals(LogoutReason.UNAUTHORIZED, g.sessionManager.lastLogoutReason.value)
    }

    @Test
    fun settingsPersist() {
        val g = graph()
        g.settings.setOnlineMode(true)
        assertEquals(1, g.settings.recordLaunch())
        val g2 = graph()
        assertTrue(g2.settings.onlineMode.value)
        assertEquals(2, g2.settings.recordLaunch())
    }
}
