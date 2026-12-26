package com.carai.app.core

import com.carai.app.core.net.AkSkSigner
import com.carai.app.core.net.HostRule
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.ServerTimeInterceptor
import com.carai.app.core.net.Url
import com.carai.app.core.time.FixedClock
import com.carai.app.core.time.ServerClock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerClockTest {
    private val server = Instant.parse("2026-01-02T03:04:05Z").toEpochMilliseconds()
    private val date = "Fri, 02 Jan 2026 03:04:05 GMT"

    /** 手机慢 10 分钟 */
    private val device = FixedClock(Instant.fromEpochMilliseconds(server - 600_000))
    private var status = 200
    private var headers = mapOf("Date" to date)

    /** 签名时间和服务器差 1 分钟以上就拒绝 */
    private val engine = MockHttpEngine().on(null, "/") { req ->
        val t = req.headers["X-Timestamp"]?.toLong() ?: server
        HttpResponse(if (t in server - 60_000..server + 60_000) status else 403, headers, "{}".encodeToByteArray())
    }
    private val graph = CoreGraph.forTest(httpEngine = engine, clock = device).also {
        it.hosts.add(HostRule(listOf("api.x.com"), headers = AkSkSigner("ak", "sk", it.serverClock)::headers))
    }
    private val http = graph.httpClient(
        HttpConfig("https://api.x.com"),
        listOf(ServerTimeInterceptor(graph.serverClock, device) { Url.host(it) == "api.x.com" }),
    )

    @Test
    fun parsesHttpDate() {
        assertEquals(server, ServerClock.parseHttpDate(date))
        assertNull(ServerClock.parseHttpDate("yesterday"))
    }

    @Test
    fun resignsAndResendsOnceWhenDeviceTimeIsWrong() = runTest {
        assertTrue(http.requestText(HttpMethod.POST, "/a").isSuccess)
        assertEquals(2, engine.requests.size)
        assertTrue(kotlin.math.abs(graph.serverClock.nowMillis() - server) <= 1_000)
        http.requestText(HttpMethod.POST, "/a")
        assertEquals(3, engine.requests.size, "校准以后不用再重发")
    }

    @Test
    fun realRejectionIsNotRepeated() = runTest {
        http.requestText(HttpMethod.GET, "/a")
        status = 403
        http.requestText(HttpMethod.GET, "/a")
        assertEquals(3, engine.requests.size)
    }

    @Test
    fun ignoresOtherHostsCdnCacheAndSmallErrors() = runTest {
        http.requestText(HttpMethod.GET, "https://other.com/a")
        headers = mapOf("Date" to date, "Age" to "120")
        http.requestText(HttpMethod.GET, "/a")
        assertEquals(0, graph.serverClock.offsetMillis)
        headers = mapOf("Date" to date)
        device.current = Instant.fromEpochMilliseconds(server + 1_000)
        http.requestText(HttpMethod.GET, "/a")
        assertEquals(0, graph.serverClock.offsetMillis)
    }
}
