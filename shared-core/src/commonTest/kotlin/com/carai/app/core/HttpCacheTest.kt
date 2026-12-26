package com.carai.app.core

import com.carai.app.core.cache.CachePolicy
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
import com.carai.app.core.net.unwrapData
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.flow.toList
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

    private suspend fun get(policy: CachePolicy, path: String = "/home", age: Long = 60_000) =
        http.get<ApiEnvelope<Home>>(path, cache = HttpCache(policy, age)).getOrNull()?.data?.v

    @Test
    fun cacheFirstUntilExpired() = runTest {
        assertEquals(listOf<Int?>(1, 1), listOf(get(CachePolicy.CACHE_FIRST), get(CachePolicy.CACHE_FIRST)))
        clock.advanceMillis(60_001)
        assertEquals(2, get(CachePolicy.CACHE_FIRST))
        assertEquals(3, http.get<ApiEnvelope<Home>>("/home").getOrNull()?.data?.v)
        assertEquals(2, get(CachePolicy.CACHE_ONLY))
    }

    @Test
    fun fallsBackWhenUnreachableButNotOnClientErrors() = runTest {
        get(CachePolicy.NETWORK_ONLY)
        reply = { MockHttpEngine.networkError() }
        assertEquals(1, get(CachePolicy.NETWORK_FIRST))
        assertTrue(http.requestRaw(HttpMethod.GET, "/home", cache = HttpCache(CachePolicy.NETWORK_FIRST)).getOrNull()!!.cache!!.stale)
        reply = { MockHttpEngine.text(503, "") }
        assertEquals(1, get(CachePolicy.NETWORK_FIRST))
        reply = { MockHttpEngine.text(404, "gone") }
        val e = http.requestText(HttpMethod.GET, "/home", cache = HttpCache(CachePolicy.NETWORK_FIRST)).errorOrNull()
        assertEquals(AppError.Http(404, "gone"), e)
    }

    @Test
    fun loadEmitsCacheThenNetworkAndKeepsDataOnFailure() = runTest {
        suspend fun load() = http.load<ApiEnvelope<Home>>("/home").unwrapData().toList()
        assertEquals(listOf(1), load().map { it.getOrNull()?.value?.v })
        val second = load().map { it.getOrNull()!! }
        assertEquals(listOf(1 to true, 2 to false), second.map { it.value.v to it.fromCache })
        assertEquals(listOf(1_000_000L, 1_000_000L), second.map { it.savedAtMillis })
        reply = { MockHttpEngine.networkError() }
        val offline = load()
        assertEquals(2, offline.first().getOrNull()?.value?.v)
        assertIs<AppError.Network>(offline.last().errorOrNull())
    }

    @Test
    fun cachedReadsSynchronouslyForFirstFrame() = runTest {
        assertNull(http.cached<ApiEnvelope<Home>>("/home", mapOf("a" to 1)))
        http.get<ApiEnvelope<Home>>("/home", mapOf("a" to 1), cache = HttpCache(CachePolicy.NETWORK_ONLY))
        assertEquals(1, http.cached<ApiEnvelope<Home>>("/home", mapOf("a" to 1))?.value?.data?.v)
        assertNull(http.cached<ApiEnvelope<Home>>("/home", mapOf("a" to 2)))
        assertNull(http.cached<List<Int>>("/home", mapOf("a" to 1)))
        assertEquals(1, engine.requests.size)
        http.removeCached("/home")
        assertNull(http.cached<ApiEnvelope<Home>>("/home", mapOf("a" to 1)))
    }

    @Test
    fun isolatedByUserAndLanguage() = runTest {
        get(CachePolicy.NETWORK_ONLY)
        user = "u2"
        assertNull(get(CachePolicy.CACHE_ONLY))
        user = "u1"
        lang = "en"
        assertNull(get(CachePolicy.CACHE_ONLY))
        lang = "zh"
        assertEquals(1, get(CachePolicy.CACHE_ONLY))
        // 请求途中切换账号：不写进新账号，也不写回旧账号
        reply = { user = "u2"; MockHttpEngine.json(200, """{"code":0,"data":{"v":9}}""") }
        get(CachePolicy.NETWORK_ONLY)
        assertNull(get(CachePolicy.CACHE_ONLY))
        store.clearUserData()
        user = "u1"
        assertNull(get(CachePolicy.CACHE_ONLY))
    }

    @Test
    fun failuresAndUncacheableResponsesAreNotStored() = runTest {
        val bad = listOf(
            MockHttpEngine.json(200, """{"code":1001,"message":"x"}"""),
            MockHttpEngine.text(500, "boom"),
            MockHttpEngine.text(200, "x".repeat(1_001)),
            HttpResponse(200, mapOf("Content-Type" to "image/png"), byteArrayOf(1)),
            HttpResponse(200, mapOf("Content-Type" to "application/json", "cache-control" to "private, no-store"), "{}".encodeToByteArray()),
        )
        bad.forEachIndexed { i, res ->
            reply = { res }
            val got = http.requestRaw(HttpMethod.GET, "/p$i", cache = HttpCache(CachePolicy.NETWORK_FIRST))
            if (res.status == 200) assertEquals(res.body.size, got.getOrNull()!!.body.size)
            assertNull(http.cached<String>("/p$i"))
        }
        assertTrue(kv.keys().none { "/p" in it })
    }

    @Test
    fun queryIsNotStoredInPlainText() = runTest {
        http.requestText(HttpMethod.GET, "/near", mapOf("lat" to "22.54321"), cache = HttpCache(CachePolicy.NETWORK_ONLY))
        assertTrue(kv.keys().any { "/near" in it })
        assertFalse(kv.keys().any { "22.54" in it })
    }

    @Test
    fun misuseFailsLoudly() = runTest {
        assertFailsWith<IllegalArgumentException> { HttpClient(engine).get<Home>("https://x/a", cache = HttpCache(CachePolicy.CACHE_FIRST)) }
        assertIs<AppResult.Failure>(http.get<Home>("/a", cache = HttpCache(CachePolicy.CACHE_THEN_NETWORK)))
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
