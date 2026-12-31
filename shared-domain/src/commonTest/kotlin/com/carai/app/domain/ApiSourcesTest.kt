package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.secure.InMemorySecureStore
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.LogoutReason
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 按业务切换真接口和 Mock：谁会碰到真服务器、假令牌不外发、换来源后不用旧数据 */
class ApiSourcesTest {
    private val disk = InMemoryKeyValueStoreFactory()
    private val secure = InMemorySecureStore()
    private val clock = FixedClock(Instant.parse("2026-12-10T00:00:00Z"))

    /** 「真服务器」：接口和 Mock 一样，记录收到了什么 */
    private val server = MockApi.install(MockHttpEngine(), clock)
    private val received get() = server.requests.map { it.url.substringBefore('?').substringAfter("/v1") }

    /** 每调一次相当于重新启动一次 App，存储是同一份 */
    private fun launch(vararg real: String, mock: Boolean = true, debug: Boolean = true) = AppGraph(
        CoreGraph.forTest(httpEngine = server, kvFactory = disk, secureStore = secure, clock = clock),
        AppConfig(useMockApi = mock, realApis = real.toSet(), debug = debug),
    ).apply { onAppStart(GuardPages("login", "agreement", "bind")) }

    private suspend fun AppGraph.signIn() = assertIs<AppResult.Success<*>>(login("13812345678", MockApi.MOCK_SMS_CODE))

    @Test
    fun onlyListedBusinessReachesServer() = runTest {
        val g = launch("service")
        assertIs<AppResult.Success<*>>(g.service.serviceRepository.home())
        assertIs<AppResult.Success<*>>(g.apiClient.requestText(HttpMethod.GET, "/car-models"))
        g.signIn()
        assertEquals(listOf("/service/home"), received)
        assertFalse(g.usesMock("service"))
        assertTrue(g.usesMock(MockApi.AUTH))
    }

    @Test
    fun nothingReachesServerByDefault() = runTest {
        val g = launch()
        g.signIn()
        g.service.serviceRepository.home()
        assertEquals(emptyList(), received)
    }

    @Test
    fun everythingReachesServerWhenMockIsOff() = runTest {
        val g = launch(mock = false)
        g.signIn()
        assertTrue("/service/home" !in received)
        g.service.serviceRepository.home()
        assertTrue("/service/home" in received)
        assertFalse(g.usesMock(MockApi.AUTH))
        assertEquals(emptyList(), g.apiSources.businesses)
    }

    @Test
    fun unknownPathStaysLocal() = runTest {
        val r = launch("service", MockApi.AUTH).apiClient.requestText(HttpMethod.POST, "/not/registered")
        assertEquals(404, assertIs<AppError.Http>(assertIs<AppResult.Failure>(r).error).status)
        assertEquals(emptyList(), received)
    }

    @Test
    fun fakeTokenIsNotSentAndFakeLoginSurvives() = runTest {
        val g = launch("feedback")
        g.signIn()
        // 真服务器要登录，返回 401：说清楚是配置问题，不能把 Mock 的登录退掉
        val r = g.apiClient.requestText(HttpMethod.GET, "/feedback")
        assertEquals(403, assertIs<AppError.Http>(assertIs<AppResult.Failure>(r).error).status)
        assertEquals(listOf("/feedback"), received)
        assertTrue(server.requests.none { "Authorization" in it.headers })
        assertTrue(g.sessionManager.isLoggedIn)
    }

    @Test
    fun realLoginTokenGoesToRealBusiness() = runTest {
        val g = launch("feedback", MockApi.AUTH)
        g.signIn()
        assertIs<AppResult.Success<*>>(g.apiClient.requestText(HttpMethod.GET, "/feedback"))
        assertEquals("Bearer ${g.sessionManager.token}", server.requests.last().headers["Authorization"])
        // 没换的业务用真登录也能读 Mock
        assertIs<AppResult.Success<*>>(g.apiClient.requestText(HttpMethod.GET, "/vehicles"))
        assertTrue("/vehicles" !in received)
    }

    @Test
    fun panelChoiceTakesEffectNextLaunchUntilConfigChanges() {
        val g = launch("service")
        g.apiSources.select("trip", true)
        assertEquals(setOf("service"), g.apiSources.active)
        assertEquals(setOf("trip", "service"), g.apiSources.selected())
        assertEquals(setOf("trip", "service"), launch("service").apiSources.active)
        launch("service").apiSources.select("service", false)
        assertEquals(setOf("trip"), launch("service").apiSources.active)
        // 配置文件改了，以配置文件为准
        assertEquals(setOf("mall"), launch("mall").apiSources.active)
        // 正式包不看面板里的选择，也不能改
        val release = launch("service", debug = false)
        release.apiSources.select("mall", true)
        assertEquals(setOf("service"), release.apiSources.selected())
    }

    @Test
    fun misspelledNameIsReported() {
        val g = launch("service", "servise")
        assertEquals(setOf("servise"), g.apiSources.unknown)
        assertEquals(setOf("service"), g.apiSources.active)
    }

    @Test
    fun changingSourceDropsOldData() = runTest {
        val first = launch()
        first.signIn()
        first.core.cache.namespace("t").put("k", "Mock 的数据", String.serializer())
        // 来源没变，都留着
        val same = launch()
        assertTrue(same.sessionManager.isLoggedIn)
        assertEquals("Mock 的数据", same.core.cache.namespace("t").getEntry("k", String.serializer())?.value)
        // 换了别的业务：缓存清掉，登录还能用
        val service = launch("service")
        assertNull(service.core.cache.namespace("t").getEntry("k", String.serializer()))
        assertTrue(service.sessionManager.isLoggedIn)
        // 登录也换了：Mock 的登录不能接着用
        val auth = launch("service", MockApi.AUTH)
        assertFalse(auth.sessionManager.isLoggedIn)
        assertEquals(LogoutReason.ENV_CHANGED, auth.sessionManager.lastLogoutReason.value)
        // 部分真 → 全部真：登录本来就是真的，不用重新登录
        auth.signIn()
        assertTrue(launch(mock = false).sessionManager.isLoggedIn)
    }
}
