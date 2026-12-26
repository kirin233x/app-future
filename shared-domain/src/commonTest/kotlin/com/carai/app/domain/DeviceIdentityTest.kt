package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.domain.agreement.Agreements
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceIdentityTest {
    private val info = DeviceInfo(PlatformType.ANDROID, "14", "0.1.0", "Xiaomi 小米14", versionCode = 7, brand = "Xiaomi", channel = "xiaomi")

    @Test
    fun deviceIdStaysTheSameUntilReinstall() {
        val kv = InMemoryKeyValueStoreFactory()
        val id = CoreGraph.forTest(kvFactory = kv, deviceInfo = info).device.deviceId
        assertTrue(id.length >= 32)
        assertEquals(id, CoreGraph.forTest(kvFactory = kv, deviceInfo = info).device.deviceId)
        assertNotEquals(id, CoreGraph.forTest(deviceInfo = info).device.deviceId)
    }

    @Test
    fun requestsCarryUserAgentAndDeviceIdOnlyAfterPrivacyAccepted() = runTest {
        val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.text(200, "ok") }
        val g = AppGraph(CoreGraph.forTest(httpEngine = engine, deviceInfo = info), AppConfig(useMockApi = false))
        g.apiClient.requestText(HttpMethod.GET, "/a")
        val before = engine.requests.last().headers
        assertEquals("CarAI/0.1.0 (Android 14; Xiaomi 14; build 7; xiaomi)", before["User-Agent"])
        assertNull(before["X-Device-Id"])
        g.agreements.accept(Agreements.PRIVACY)
        g.apiClient.requestText(HttpMethod.GET, "/b")
        assertEquals(g.core.device.deviceId, engine.requests.last().headers["X-Device-Id"])
    }
}
