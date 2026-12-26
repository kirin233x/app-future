package com.carai.app.core

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeHttpEngine
import com.carai.app.core.crypto.Digest
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.AkSkSigner
import com.carai.app.core.net.HostRule
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.net.TlsTrust
import com.carai.app.core.net.Url
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HostRulesTest {
    private val pem = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----"
    private val pin = "sha256/47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU="
    private val engine = MockHttpEngine().on(null, "/") { MockHttpEngine.text(200, "ok") }
    private val core = CoreGraph.forTest(httpEngine = engine)

    private suspend fun sent(url: String, headers: Map<String, String> = emptyMap()): HttpRequest {
        core.httpClient(HttpConfig()).requestText(HttpMethod.GET, url, headers = headers)
        return engine.requests.last()
    }

    @Test
    fun hostParsing() {
        assertEquals("a.com", Url.host("https://A.com:8443/x?u=https://b.com"))
        assertEquals("evil.com", Url.host("https://a.com@evil.com/x"))
        assertEquals("evil.com", Url.host("https://evil.com\\@a.com"))
        assertEquals("[::1]", Url.host("http://[::1]:80/"))
        assertEquals("", Url.host("/relative"))
        assertEquals("/x/y", Url.path("https://a.com/x/y?z=/1"))
        assertEquals("/", Url.path("https://a.com?z=1"))
    }

    @Test
    fun headersOnlyGoToMatchingHttpsHosts() = runTest {
        core.hosts.add(HostRule(listOf("api.x.com", "*.y.com"), headers = { mapOf("X-Access-Key" to "ak") }))
        assertEquals("ak", sent("https://api.x.com/a").headers["X-Access-Key"])
        assertEquals("ak", sent("https://a.b.y.com/a").headers["X-Access-Key"])
        listOf("https://x.com/a", "https://y.com/a", "https://evily.com/a", "https://api.x.com.evil.com/a", "https://evil.com/?https://api.x.com/", "http://api.x.com/a").forEach {
            assertNull(sent(it).headers["X-Access-Key"], it)
        }
        val own = sent("https://api.x.com/a", mapOf("x-access-key" to "mine")).headers
        assertEquals(listOf("mine"), own.filterKeys { it.equals("X-Access-Key", ignoreCase = true) }.values.toList())
    }

    @Test
    fun signature() = runTest {
        val clock = FixedClock(Instant.fromEpochMilliseconds(1_000))
        var n = 0
        val signer = AkSkSigner("ak", "sk", clock) { "n${++n}" }
        core.hosts.add(HostRule(listOf("api.x.com"), headers = signer::headers))
        core.httpClient(HttpConfig("https://api.x.com/v1")).requestText(HttpMethod.POST, "/order", mapOf("b" to 2, "a" to 1), body = jsonBody(mapOf("k" to "v")))
        val h = engine.requests.last().headers
        val text = "POST\n/v1/order\na=1&b=2\n1000\nn1\n${Digest.sha256Hex("""{"k":"v"}""")}"
        assertEquals(Digest.hmacSha256Hex("sk", text), h["X-Signature"])
        assertEquals("ak", h["X-Access-Key"])
        assertTrue(h.values.none { it == "sk" })
    }

    @Test
    fun retriesAreSignedAgain() = runTest {
        var n = 0
        val flaky = MockHttpEngine().on(null, "/") { MockHttpEngine.text(503, "") }
        core.hosts.add(HostRule(listOf("api.x.com"), headers = AkSkSigner("ak", "sk", FixedClock(Instant.fromEpochMilliseconds(1))) { "n${++n}" }::headers))
        core.httpClient(HttpConfig("https://api.x.com"), listOf(RetryInterceptor(1, 1)), engine = flaky).requestText(HttpMethod.GET, "/a")
        assertEquals(listOf<String?>("n1", "n2"), flaky.requests.map { it.headers["X-Nonce"] })
    }

    @Test
    fun certificatesReachTheNativeSide() = runTest {
        core.hosts.add(HostRule(listOf("inner.x.com"), tls = TlsTrust(listOf(pem), listOf(pin))))
        assertNotNull(sent("https://inner.x.com/a").tls)
        assertNull(sent("https://api.x.com/a").tls)
        var params = ""
        val ch = FakeNativeChannel().onAsync("KRHttpModule.request") { p, emit ->
            params = p.toString()
            emit("""{"event":"error","code":"tls","message":"untrusted"}""")
        }
        var calls = 0
        val http = CoreGraph.forTest(httpEngine = NativeHttpEngine(ch)).apply { hosts.add(HostRule(listOf("inner.x.com"), tls = TlsTrust(listOf(pem), listOf(pin)))) }
            .httpClient(HttpConfig("https://inner.x.com"), listOf(RetryInterceptor(3, 1), Interceptor { chain -> calls++; chain.proceed(chain.request) }))
        val e = assertIs<AppError.Network>(http.requestText(HttpMethod.GET, "/a").errorOrNull())
        assertTrue("证书" in e.message)
        assertTrue("BEGIN CERTIFICATE" in params && pin in params)
        assertEquals(1, calls)
    }

    @Test
    fun skipVerifyOnlyWorksWhenAllowed() = runTest {
        core.hosts.add(HostRule(listOf("dev.x.com"), tls = TlsTrust.SKIP))
        core.hosts.add(HostRule(listOf("inner.x.com"), tls = TlsTrust(listOf(pem))))
        core.hosts.skipAll = { true }
        // 正式包：两种写法都不生效，其他证书配置不受影响
        assertNull(sent("https://dev.x.com/a").tls)
        assertNull(sent("https://other.com/a").tls)
        assertEquals(listOf(pem), sent("https://inner.x.com/a").tls?.certificates)
        core.hosts.allowSkipVerify = true
        listOf("https://dev.x.com/a", "https://other.com/a", "https://inner.x.com/a").forEach { assertEquals(true, sent(it).tls?.skipVerify, it) }
        core.hosts.skipAll = { false }
        assertEquals(true, sent("https://dev.x.com/a").tls?.skipVerify)
        assertNull(sent("https://other.com/a").tls)
    }

    @Test
    fun invalidTlsConfigIsRejected() {
        assertFailsWith<IllegalArgumentException> { TlsTrust() }
        assertFailsWith<IllegalArgumentException> { TlsTrust(listOf("abc")) }
        assertFailsWith<IllegalArgumentException> { TlsTrust(listOf("$pem\n-----BEGIN ${"PRIVATE"} KEY-----")) }
        assertFailsWith<IllegalArgumentException> { TlsTrust(pins = listOf("sha256/abc")) }
    }

    @Test
    fun acceptEncoding() = runTest {
        val http = HttpClient(engine, HttpConfig("https://x"))
        http.requestText(HttpMethod.GET, "/a")
        assertEquals("gzip", engine.requests.last().headers["Accept-Encoding"])
        http.requestText(HttpMethod.GET, "/a", headers = mapOf("accept-encoding" to "identity"))
        assertEquals(1, engine.requests.last().headers.keys.count { it.equals("accept-encoding", ignoreCase = true) })
        http.download("/f", "/tmp/f")
        assertEquals("identity", engine.requests.last().headers["Accept-Encoding"])
    }
}
