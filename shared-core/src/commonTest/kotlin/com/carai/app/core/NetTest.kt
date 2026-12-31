package com.carai.app.core

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HeadersInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.net.Url
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetTest {
    @Serializable
    data class User(val id: Int, val name: String, val vip: Boolean = false)

    @Serializable
    data class LoginReq(val phone: String, val code: String)

    @Test
    fun mockGroupsTellWhichBusinessARequestBelongsTo() = runTest {
        val engine = MockHttpEngine()
        engine.route(HttpMethod.GET, "/ping") { MockHttpEngine.text(200, "") }
        val given = engine.group("order") {
            route(HttpMethod.GET, "/orders/{id}") { MockHttpEngine.text(200, "") }
            group("review") { route(HttpMethod.POST, "/orders/{id}/review") { MockHttpEngine.text(200, "") } }
            route(HttpMethod.GET, "/orders") { MockHttpEngine.text(200, "") }
            7
        }
        assertEquals(7, given)
        assertEquals(listOf("order", "review"), engine.groups)
        fun owner(method: HttpMethod, path: String) = engine.groupOf(HttpRequest(method, "https://x.com/v1$path"))
        assertEquals("order", owner(HttpMethod.GET, "/orders?page=1"))
        assertEquals("review", owner(HttpMethod.POST, "/orders/3/review"))
        assertNull(owner(HttpMethod.GET, "/ping"))
        assertNull(owner(HttpMethod.POST, "/orders"))
        assertFailsWith<IllegalArgumentException> { engine.group("order") {} }
    }

    @Test
    fun urlBuildAndEncode() {
        assertEquals("https://a.com/api/v1/user?id=1&q=%E4%BD%A0%E5%A5%BD%20x", Url.build("https://a.com/api/", "/v1/user", mapOf("id" to 1, "q" to "你好 x", "skip" to null)))
        assertEquals("https://b.com/x?a=1&a=2", Url.build("https://a.com", "https://b.com/x", mapOf("a" to listOf(1, 2))))
        assertEquals("你好 x", Url.decode("%E4%BD%A0%E5%A5%BD%20x"))
    }

    @Test
    fun getDecodesJsonAndIgnoresUnknownKeys() = runTest {
        val engine = MockHttpEngine().on(HttpMethod.GET, "/user") { MockHttpEngine.json(200, """{"id":1,"name":"Ann","extra":true}""") }
        val http = HttpClient(engine, HttpConfig(baseUrl = "https://api.test"))
        val user = http.get<User>("/user", mapOf("id" to 1)).getOrNull()
        assertEquals(User(1, "Ann"), user)
        assertEquals("https://api.test/user?id=1", engine.requests.single().url)
    }

    @Test
    fun postSendsJsonBodyAndHeaders() = runTest {
        val engine = MockHttpEngine().on(HttpMethod.POST, "/login") { req ->
            MockHttpEngine.json(200, """{"code":0,"message":"ok","data":{"id":7,"name":"${req.body!!.decodeToString().length}"}}""")
        }
        val http = HttpClient(engine, HttpConfig("https://api.test"), listOf(HeadersInterceptor { mapOf("X-App" to "1") }))
        val res = http.post<ApiEnvelope<User>>("/login", jsonBody(LoginReq("138", "1234"))).unwrap()
        assertEquals(7, res.getOrNull()?.id)
        val req = engine.requests.single()
        assertEquals("""{"phone":"138","code":"1234"}""", req.body!!.decodeToString())
        assertTrue(req.headers["Content-Type"]!!.startsWith("application/json"))
        assertEquals("1", req.headers["X-App"])
    }

    @Test
    fun errorsAreNormalized() = runTest {
        val engine = MockHttpEngine()
            .on(null, "/500") { MockHttpEngine.text(500, "boom") }
            .on(null, "/401") { MockHttpEngine.text(401, "") }
            .on(null, "/bad") { MockHttpEngine.json(200, "not json") }
            .on(null, "/down") { MockHttpEngine.networkError() }
            .on(null, "/biz") { MockHttpEngine.json(200, """{"code":1001,"message":"余额不足"}""") }
        val http = HttpClient(engine, HttpConfig("https://x"))
        assertIs<AppError.Http>(http.get<User>("/500").errorOrNull())
        assertIs<AppError.Unauthorized>(http.get<User>("/401").errorOrNull())
        assertIs<AppError.Parse>(http.get<User>("/bad").errorOrNull())
        assertIs<AppError.Network>(http.get<User>("/down").errorOrNull())
        val biz = http.get<ApiEnvelope<User>>("/biz").unwrap().errorOrNull()
        assertEquals(AppError.Business(1001, "余额不足"), biz)
    }

    @Test
    fun retryOnlyIdempotentRequests() = runTest {
        var calls = 0
        val engine = MockHttpEngine().on(null, "/flaky") {
            calls++
            if (calls < 3) MockHttpEngine.text(503, "") else MockHttpEngine.json(200, """{"id":1,"name":"ok"}""")
        }
        val http = HttpClient(engine, HttpConfig("https://x"), listOf(RetryInterceptor(maxRetries = 2, initialDelayMs = 1)))
        assertTrue(http.get<User>("/flaky") is AppResult.Success)
        assertEquals(3, calls)
        calls = 0
        assertIs<AppError.Http>(http.post<User>("/flaky").errorOrNull())
        assertEquals(1, calls)
    }
}
