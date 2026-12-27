package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvIds
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackerProvider
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.message.NotificationPrefs
import com.carai.app.domain.message.SyncPrefsHandler
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 埋点、崩溃上报、设备标识都跟着隐私授权走 */
class TelemetryTest {
    private val events = mutableListOf<String>()
    private val users = mutableListOf<String?>()
    private var params: Map<String, Any?> = emptyMap()
    private val engine = MockHttpEngine().on(HttpMethod.GET, "/ping") { MockHttpEngine.text(200, "ok") }
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = engine, trackerProvider = object : TrackerProvider {
            override val name = "count"
            override fun track(event: TrackEvent) { events += event.name }
            override fun setUserId(userId: String?) { users += userId }
            override fun setCommonParams(params: Map<String, Any?>) { this@TelemetryTest.params = params }
        }),
        AppConfig(useMockApi = false),
    )

    private fun start() = graph.onAppStart(GuardPages("login", "agreement", "bind"))
    private fun login(id: String) = graph.sessionManager.login(Session("t-$id", user = User(id, id)))

    private suspend fun deviceHeader(): String? {
        graph.apiClient.requestText(HttpMethod.GET, "/ping")
        return engine.requests.last().headers["X-Device-Id"]
    }

    @Test
    fun consentCanBeGivenWithdrawnAndGivenAgain() = runTest {
        start()
        graph.core.tracker.click("before")
        assertTrue(events.isEmpty() && !graph.core.crash.uploadEnabled)
        assertNull(deviceHeader())
        repeat(2) { round ->
            graph.agreements.accept(Agreements.PRIVACY)
            graph.core.tracker.click("on$round")
            assertTrue(graph.core.crash.uploadEnabled)
            assertEquals(graph.core.device.deviceId, deviceHeader())
            graph.agreements.revoke(Agreements.PRIVACY)
            graph.core.tracker.click("off$round")
            assertFalse(graph.core.crash.uploadEnabled)
            assertNull(deviceHeader())
        }
        assertEquals(listOf("on0", "on1"), events)
    }

    @Test
    fun startingAgainDoesNotRegisterTwice() {
        repeat(3) { start() }
        repeat(2) { graph.agreements.accept(Agreements.PRIVACY); graph.agreements.revoke(Agreements.PRIVACY) }
        graph.agreements.accept(Agreements.PRIVACY)
        users.clear()
        login("u1")
        assertEquals(listOf<String?>("u1"), users, "每次登录只通知一次")
    }

    @Test
    fun switchingEnvClearsTheAccountAndUpdatesParams() {
        start()
        graph.agreements.accept(Agreements.PRIVACY)
        login("u1")
        graph.core.cache.put("k", "v", kotlinx.serialization.serializer<String>())
        graph.core.offline.enqueue(SyncPrefsHandler.TYPE, NotificationPrefs(), NotificationPrefs.serializer())
        assertTrue(graph.env.switchTo(EnvIds.PRE))
        assertFalse(graph.sessionManager.isLoggedIn)
        assertNull(graph.core.cache.getEntry("k", kotlinx.serialization.serializer<String>()))
        assertTrue(graph.core.offline.tasks.value.isEmpty())
        assertEquals(EnvIds.PRE, params["env"])
    }
}
