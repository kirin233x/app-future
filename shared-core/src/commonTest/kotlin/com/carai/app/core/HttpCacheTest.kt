package com.carai.app.core

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.json.asString
import com.carai.app.core.json.jsonBody
import com.carai.app.core.json.path
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpCache
import com.carai.app.core.net.HttpCacheInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HttpCacheTest {
    @Serializable
    data class Home(val v: Int)

    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
    private var user: String? = "u1"
    private var lang = "zh"
    private val kv = InMemoryKeyValueStore()
    private val store = CacheStore(kv, clock) { user }
    private var n = 0
    private var reply: suspend () -> HttpResponse = { MockHttpEngine.json(200, """{"code":0,"data":{"v":${++n}}}""") }
    private val engine = MockHttpEngine().on(null, "/") { reply() }
    private val http = HttpClient(engine, HttpConfig("https://x.test"), listOf(HttpCacheInterceptor(store.namespace("http", perUser = true), { lang }, maxChars = 1_000)))

    private suspend fun fetch(store: Boolean = true, path: String = "/home", query: Map<String, Any?> = emptyMap()) =
        http.get<ApiEnvelope<Home>>(path, query, if (store) HttpCache.STORE else emptyMap())

    private fun saved(path: String = "/home", query: Map<String, Any?> = emptyMap()) = http.cached<ApiEnvelope<Home>>(path, query)?.value?.data?.v

    @Test
    fun onlyRequestsWithTheHeaderAreStored() = runTest {
        fetch(store = false)
        assertNull(saved())
        http.get<ApiEnvelope<Home>>("/home", headers = mapOf(HttpCache.HEADER to "false"))
        assertNull(saved())
        http.get<ApiEnvelope<Home>>("/home", headers = mapOf("x-cache-store" to "TRUE"))
        assertEquals(3, saved())
        // 只在 App 内部用，不发给服务端
        assertTrue(engine.requests.all { r -> r.headers.keys.none { it.equals(HttpCache.HEADER, ignoreCase = true) } })
    }

    @Test
    fun requestsNeverReturnTheCache() = runTest {
        assertEquals(listOf<Int?>(1, 2), listOf(fetch(), fetch()).map { it.getOrNull()?.data?.v })
        reply = { MockHttpEngine.networkError() }
        assertIs<AppError.Network>(fetch().errorOrNull())
        assertEquals(2, saved())
        assertEquals(3, engine.requests.size)
    }

    @Test
    fun readByQueryAndRemove() = runTest {
        fetch(query = mapOf("a" to 1))
        clock.advanceMillis(5_000)
        val hit = http.cached<ApiEnvelope<Home>>("/home", mapOf("a" to 1))!!
        assertEquals(true to 1_000_000L, hit.fromCache to hit.savedAtMillis)
        assertNull(saved(query = mapOf("a" to 2)))
        assertNull(http.cached<List<Int>>("/home", mapOf("a" to 1)))
        http.removeCached("/home")
        assertNull(saved(query = mapOf("a" to 1)))
    }

    @Test
    fun isolatedByUserAndLanguage() = runTest {
        fetch()
        user = "u2"
        assertNull(saved())
        user = "u1"
        lang = "en"
        assertNull(saved())
        lang = "zh"
        assertEquals(1, saved())
        // 请求途中切换账号：不写进新账号，也不写回旧账号
        reply = { user = "u2"; MockHttpEngine.json(200, """{"code":0,"data":{"v":9}}""") }
        assertEquals(9, fetch().getOrNull()?.data?.v)
        assertNull(saved())
        user = "u1"
        assertEquals(1, saved())
        store.clearUserData()
        assertNull(saved())
    }

    @Test
    fun failuresAndUncacheableResponsesKeepTheOldCache() = runTest {
        fetch()
        listOf(
            MockHttpEngine.json(200, """{"code":1001,"message":"x"}"""),
            MockHttpEngine.text(500, "boom"),
            MockHttpEngine.text(200, "x".repeat(1_001)),
            HttpResponse(200, mapOf("Content-Type" to "image/png"), byteArrayOf(1)),
            HttpResponse(200, mapOf("Content-Type" to "application/json", "cache-control" to "private, no-store"), "{}".encodeToByteArray()),
        ).forEach { res ->
            reply = { res }
            val got = http.requestRaw(HttpMethod.GET, "/home", headers = HttpCache.STORE)
            if (res.status == 200) assertEquals(res.body.size, got.getOrNull()!!.body.size) else assertEquals(AppError.Http(500, "boom"), got.errorOrNull())
            assertEquals(1, saved())
        }
    }

    @Test
    fun queryIsNotStoredInPlainText() = runTest {
        fetch(path = "/near", query = mapOf("lat" to "22.54321"))
        assertTrue(kv.keys().any { "/near" in it })
        assertFalse(kv.keys().any { "22.54" in it })
    }

    @Test
    fun misuseFailsLoudly() = runTest {
        assertFailsWith<IllegalArgumentException> { HttpClient(engine).get<Home>("https://x/a", headers = HttpCache.STORE) }
        assertIs<AppResult.Failure>(http.post<Home>("/a", headers = HttpCache.STORE))
        assertTrue(engine.requests.isEmpty())
    }

    @Test
    fun returnForms() = runTest {
        reply = { MockHttpEngine.json(201, """{"v":7}""") }
        assertEquals(Home(7), http.get<Home>("/a").getOrNull())
        assertEquals("""{"v":7}""", http.requestText(HttpMethod.GET, "/a").getOrNull())
        assertEquals("7", http.requestJson(HttpMethod.POST, "/a", body = jsonBody(Home(1))).getOrNull()?.path("v").asString())
        assertEquals("""{"v":1}""", engine.requests.last().body?.decodeToString())
        val raw = assertNotNull(http.requestRaw(HttpMethod.GET, "/a").getOrNull())
        assertEquals(201, raw.status)
        assertEquals("application/json", raw.header("content-type"))
        assertTrue(raw.body.isNotEmpty())
        reply = { MockHttpEngine.text(200, "not json") }
        assertIs<AppError.Parse>(http.requestJson(HttpMethod.GET, "/a").errorOrNull())
    }
}
