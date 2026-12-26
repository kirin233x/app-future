package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApiHostsTest {
    private val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.text(200, "ok") }

    @Test
    fun signsOnlyBusinessRequestsWhenConfigured() = runTest {
        val g = AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(apiBaseUrl = "https://api.car.com/v1", useMockApi = false, apiAccessKey = "ak", apiSecretKey = "sk", debug = false))
        g.apiClient.requestText(HttpMethod.GET, "/ping")
        assertEquals("ak", engine.requests.last().headers["X-Access-Key"])
        g.core.httpClient(HttpConfig()).requestText(HttpMethod.GET, "https://other.com/a")
        assertNull(engine.requests.last().headers["X-Access-Key"])
        val plain = AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(apiBaseUrl = "https://api.car.com/v1", useMockApi = false))
        plain.apiClient.requestText(HttpMethod.GET, "/ping")
        assertNull(engine.requests.last().headers["X-Signature"])
    }
}
