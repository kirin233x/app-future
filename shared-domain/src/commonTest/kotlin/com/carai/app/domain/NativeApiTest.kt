package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.NativeApi
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.json.asString
import com.carai.app.core.json.path
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.host.NativeEndpoints
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.LoginRequired
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 原生页面经 NativeApi 调用共享逻辑：与 Kuikly 页面共用同一个 AppGraph（登录态、路由拦截、埋点） */
class NativeApiTest {
    private fun setup(nav: RecordingNavigator = RecordingNavigator(), tracker: MemoryTrackerProvider = MemoryTrackerProvider()): Pair<AppGraph, NativeApi> {
        val g = AppGraph(CoreGraph.forTest(navigator = nav, trackerProvider = tracker), AppConfig(useMockApi = true))
        g.onAppStart(GuardPages("login", "agreement", "bind"))
        g.agreements.accept(Agreements.PRIVACY)
        val api = NativeApi()
        NativeEndpoints.register(api, g)
        return g to api
    }

    @Test
    fun loginThroughApiUpdatesSharedSessionAndPushesTopic() = runTest {
        val (g, api) = setup()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        api.scope = scope
        val pushes = mutableListOf<String>()
        api.subscribe("session") { pushes += it }
        advanceUntilIdle()
        assertEquals(JsonNull, parseNativeObject(pushes.single())["data"])

        var reply = ""
        api.call("auth.login", """{"phone":"13812345678","code":"${MockApi.MOCK_SMS_CODE}"}""") { reply = it }
        advanceUntilIdle()
        val r = parseNativeObject(reply)
        assertEquals("true", r["ok"].asString())
        assertEquals("138****5678", r.path("data.phone").asString())
        assertFalse(reply.contains("token"), "不能把 token 暴露给原生")
        assertTrue(g.sessionManager.isLoggedIn)
        assertEquals("u_5678", parseNativeObject(pushes.last()).path("data.userId").asString())

        // Kuikly 侧登出，原生订阅同样收到
        g.logout()
        advanceUntilIdle()
        assertEquals(JsonNull, parseNativeObject(pushes.last())["data"])
        scope.cancel()
    }

    @Test
    fun errorsAndRouterInterceptors() = runTest {
        val nav = RecordingNavigator()
        val (g, api) = setup(nav)
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        api.scope = scope
        g.core.router.register(RouteMeta("native/profile", requires = setOf(LoginRequired)))
        var wrongCode = ""
        var missing = ""
        var unknown = ""
        api.call("auth.login", """{"phone":"13812345678","code":"000000"}""") { wrongCode = it }
        api.call("auth.login", "{}") { missing = it }
        api.call("nope", "{}") { unknown = it }
        api.call("router.open", """{"page":"native/profile","params":{"from":"native"}}""") {}
        advanceUntilIdle()
        assertEquals("false", parseNativeObject(wrongCode)["ok"].asString())
        assertEquals("invalid_params", parseNativeObject(missing)["code"].asString())
        assertEquals("not_found", parseNativeObject(unknown)["code"].asString())
        assertEquals("login", nav.opened.last().page)
        assertEquals("native/profile", nav.opened.last().params["redirect"])
        scope.cancel()
    }

    @Test
    fun trackerAndTheme() = runTest {
        val mem = MemoryTrackerProvider()
        val (g, api) = setup(tracker = mem)
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        api.scope = scope
        var theme = ""
        api.subscribe("theme") { theme = it }
        api.call("tracker.pageView", """{"page":"native/profile"}""") {}
        api.call("theme.set", """{"mode":"dark"}""") {}
        advanceUntilIdle()
        assertEquals("native/profile", mem.events.last { it.name == "page_view" }.params["page"])
        assertEquals("true", parseNativeObject(theme).path("data.dark").asString())
        assertTrue(g.core.theme.isDark.value)
        scope.cancel()
    }
}
