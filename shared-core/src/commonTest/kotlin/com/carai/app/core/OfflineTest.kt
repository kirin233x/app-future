package com.carai.app.core

import com.carai.app.core.cache.CacheLimits
import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.cache.Cached
import com.carai.app.core.net.Backoff
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.net.SingleFlight
import com.carai.app.core.offline.DropReason
import com.carai.app.core.offline.OfflineHandler
import com.carai.app.core.offline.OfflineQueue
import com.carai.app.core.offline.OfflineTask
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.serializer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineTest {
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000_000))
    private val str = String.serializer()
    private val offline = AppResult.Failure(AppError.Network("offline"))

    // ---------------------------------------------------------------- 缓存

    @Test
    fun lruEvictsLeastRecentlyUsed() {
        val kv = InMemoryKeyValueStore()
        val cache = CacheStore(kv, clock, limits = CacheLimits(maxEntries = 3))
        listOf("a", "b", "c").forEach { cache.put(it, it, str); clock.advanceMillis(1) }
        cache.getEntry("a", str)
        clock.advanceMillis(1)
        cache.put("d", "d", str)
        assertNull(cache.getEntry("b", str))
        assertNotNull(cache.getEntry("a", str))
        assertEquals(3, cache.stats().entries)
        // 索引持久化：新实例的统计一致
        assertEquals(3, CacheStore(kv, clock).stats().entries)
    }

    @Test
    fun capacityByCharsAndOversizedValue() {
        val cache = CacheStore(InMemoryKeyValueStore(), clock, limits = CacheLimits(maxChars = 300))
        repeat(5) { cache.put("k$it", "x".repeat(80), str); clock.advanceMillis(1) }
        assertTrue(cache.stats().chars <= 300)
        assertNotNull(cache.getEntry("k4", str))
        cache.put("k4", "x".repeat(400), str)
        // 放不下的新值不能让旧值冒充最新数据
        assertNull(cache.getEntry("k4", str))
    }

    @Test
    fun versionAndUserIsolation() {
        var user: String? = "u1"
        val cache = CacheStore(InMemoryKeyValueStore(), clock) { user }
        cache.namespace("feed", version = 1).put("k", "old", str)
        assertNull(cache.namespace("feed", version = 2).getEntry("k", str))

        val mine = cache.namespace("mine", perUser = true)
        val shared = cache.namespace("shared")
        mine.put("k", "u1", str); shared.put("k", "all", str)
        user = "u2"
        assertNull(mine.getEntry("k", str))
        user = "u1"
        assertEquals("u1", mine.getEntry("k", str)?.value)
        cache.clearUserData()
        assertNull(mine.getEntry("k", str))
        assertEquals("all", shared.getEntry("k", str)?.value)
        shared.clear()
        assertNull(shared.getEntry("k", str))
    }

    @Test
    fun offlineFallsBackToStaleCache() = runTest {
        val cache = CacheStore(InMemoryKeyValueStore(), clock)
        suspend fun fetch(r: AppResult<String>, p: CachePolicy = CachePolicy.NETWORK_FIRST) = cache.fetch("k", str, 1000, p) { r }
        assertIs<AppResult.Failure>(fetch(offline))
        assertEquals(false, fetch(AppResult.Success("v1")).getOrNull()!!.stale)
        val fallback = fetch(offline).getOrNull()!!
        assertEquals("v1", fallback.value); assertTrue(fallback.stale && fallback.fromCache)
        clock.advanceMillis(2000)
        assertTrue(fetch(offline, CachePolicy.CACHE_FIRST).getOrNull()!!.stale)
        // 服务器明确拒绝时不能拿缓存掩盖
        assertIs<AppResult.Failure>(fetch(AppResult.Failure(AppError.Http(404, ""))))
        val both = cache.load("k", str, 1000) { offline }.toList()
        assertEquals(true, (both[0] as AppResult.Success<Cached<String>>).value.stale)
        assertIs<AppResult.Failure>(both[1])
    }

    @Test
    fun resultOfPreviousUserIsNotCached() = runTest {
        var user: String? = "u1"
        val cache = CacheStore(InMemoryKeyValueStore(), clock) { user }.namespace("mine", perUser = true)
        cache.fetch("k", str, 1000) { user = "u2"; AppResult.Success("secret") }
        assertNull(cache.getEntry("k", str))
        user = "u1"
        assertNull(cache.getEntry("k", str))
    }

    // ---------------------------------------------------------------- 去重 / 重试

    @Test
    fun singleFlightSharesResultAndSurvivesCancelledLeader() = runTest {
        val flight = SingleFlight<Int>()
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val block: suspend () -> Int = { calls++; gate.await(); 7 }
        val leader = launch { flight.run("k", block) }
        runCurrent()
        val a = async { flight.run("k", block) }
        val b = async { flight.run("k", block) }
        runCurrent()
        assertEquals(1, calls)
        leader.cancel(); runCurrent()
        gate.complete(Unit)
        assertEquals(7, a.await()); assertEquals(7, b.await())
        assertEquals(2, calls)
        assertEquals(7, flight.run("k", block))
        assertEquals(3, calls)
    }

    private class CountingEngine(val statuses: ArrayDeque<Int> = ArrayDeque()) : HttpEngine {
        var calls = 0
        override suspend fun execute(request: HttpRequest): HttpResponse {
            calls++
            kotlinx.coroutines.delay(10)
            return HttpResponse(statuses.removeFirstOrNull() ?: 200, emptyMap(), "ok".encodeToByteArray())
        }
    }

    @Test
    fun dedupeOnlyConcurrentIdenticalGets() = runTest {
        val engine = CountingEngine()
        val http = HttpClient(engine, HttpConfig("https://x.test"), listOf(DedupeInterceptor()))
        listOf(async { http.requestText(com.carai.app.core.net.HttpMethod.GET, "/a") }, async { http.requestText(com.carai.app.core.net.HttpMethod.GET, "/a") }, async { http.requestText(com.carai.app.core.net.HttpMethod.GET, "/b") }).forEach { it.await() }
        assertEquals(2, engine.calls)
        http.requestText(com.carai.app.core.net.HttpMethod.GET, "/a")
        assertEquals(3, engine.calls)
    }

    /** 数据变过之后发出的 GET，不能等变化之前发出的那个 */
    @Test
    fun getsAreNotMergedAcrossAChange() = runTest {
        val sent = mutableListOf<HttpRequest>()
        val gate = CompletableDeferred<Unit>()
        val engine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                sent += request
                if (sent.size == 1) gate.await()
                return HttpResponse(200, emptyMap(), "${sent.size}".encodeToByteArray())
            }
        }
        val http = HttpClient(engine, HttpConfig("https://x.test"), listOf(DedupeInterceptor()))
        val old = async { http.requestText(HttpMethod.GET, "/a") }
        runCurrent()
        assertIs<AppResult.Success<String>>(http.requestText(HttpMethod.GET, "/a", headers = DedupeInterceptor.FRESH))
        assertEquals(2, sent.size)
        assertTrue(sent.last().headers.keys.none { it.startsWith("X-") }, "内部标记不能发出去：${sent.last().headers}")
        gate.complete(Unit); old.await()

        val before = CompletableDeferred<Unit>()
        val slow = object : HttpEngine {
            var gets = 0
            override suspend fun execute(request: HttpRequest): HttpResponse {
                if (request.method == HttpMethod.GET && ++gets == 1) before.await()
                return HttpResponse(200, emptyMap(), "ok".encodeToByteArray())
            }
        }
        val other = HttpClient(slow, HttpConfig("https://x.test"), listOf(DedupeInterceptor()))
        val first = async { other.requestText(HttpMethod.GET, "/a") }
        runCurrent()
        other.requestText(HttpMethod.POST, "/a")
        other.requestText(HttpMethod.GET, "/a")
        assertEquals(2, slow.gets)
        before.complete(Unit); first.await()
    }

    @Test
    fun retryWritesOnlyWithIdempotencyKey() = runTest {
        val engine = CountingEngine(ArrayDeque(listOf(500)))
        val http = HttpClient(engine, HttpConfig("https://x.test"), listOf(RetryInterceptor()))
        assertIs<AppResult.Failure>(http.requestText(com.carai.app.core.net.HttpMethod.POST, "/a"))
        engine.statuses.addAll(listOf(500, 503))
        assertIs<AppResult.Success<String>>(http.requestText(com.carai.app.core.net.HttpMethod.POST, "/a", headers = mapOf(IDEMPOTENCY_KEY_HEADER to "1")))
        assertEquals(4, engine.calls)
    }

    @Test
    fun backoffGrowsAndIsCapped() {
        val r = Random(1)
        repeat(30) { i ->
            val d = Backoff.delayMs(i, 1000, maxMs = 60_000, random = r)
            val full = (1000L shl i.coerceAtMost(20)).coerceAtMost(60_000)
            assertTrue(d in (full * 8 / 10)..full, "attempt $i: $d")
        }
    }

    // ---------------------------------------------------------------- 离线队列

    private inner class Handler(var reply: suspend (String, OfflineTask) -> AppResult<*>) : OfflineHandler<String>("like", str) {
        val sent = mutableListOf<String>()
        val dropped = mutableListOf<Pair<String, DropReason>>()
        override suspend fun execute(payload: String, task: OfflineTask): AppResult<*> { sent += payload; return reply(payload, task) }
        override fun onDropped(payload: String, reason: DropReason, error: AppError?) { dropped += payload to reason }
    }

    @Test
    fun queueKeepsOrderMergesAndResumesAfterRestart() = runTest {
        val kv = InMemoryKeyValueStore()
        val net = NetworkMonitor().apply { update(NetworkType.NONE) }
        val q1 = OfflineQueue(kv, clock, net)
        q1.enqueue("like", "a:1", str, mergeKey = "a")
        q1.enqueue("like", "b:1", str, mergeKey = "b")
        q1.enqueue("like", "a:0", str, mergeKey = "a")

        // 进程重启
        val q2 = OfflineQueue(kv, clock, net)
        val ids = mutableListOf<String>()
        var up = false
        val h = Handler { _, t -> ids += t.id; if (up) AppResult.Success(1) else offline }
        q2.register(h)
        val job = q2.start(backgroundScope)
        runCurrent()
        assertEquals(emptyList(), h.sent)
        net.update(NetworkType.WIFI); runCurrent()
        assertEquals(listOf("b:1"), h.sent)
        up = true
        advanceTimeBy(2_001)
        assertEquals(listOf("b:1", "b:1", "a:0"), h.sent)
        // 重试用同一个幂等键
        assertEquals(ids[0], ids[1])
        assertTrue(q2.tasks.value.isEmpty())
        assertTrue(OfflineQueue(kv, clock, net).tasks.value.isEmpty())
        // 在线时入队立即提交
        q2.enqueue("like", "c:1", str); runCurrent()
        assertEquals("c:1", h.sent.last())
        job.cancel()
    }

    @Test
    fun queueDropsRejectedExhaustedAndExpired() = runTest {
        val q = OfflineQueue(InMemoryKeyValueStore(), clock, NetworkMonitor(), maxAttempts = 2, maxAgeMs = 1000)
        val h = Handler { p, _ -> if (p == "gone") AppResult.Failure(AppError.Http(404, "")) else AppResult.Failure(AppError.Http(503, "")) }
        q.register(h)
        q.enqueue("like", "gone", str); q.enqueue("like", "down", str)
        assertEquals(false, q.flush())
        assertEquals(listOf("gone" to DropReason.REJECTED), h.dropped)
        assertEquals(1, q.tasks.value.single().attempts)
        assertEquals(true, q.flush())
        assertEquals("down" to DropReason.EXHAUSTED, h.dropped.last())
        q.enqueue("like", "late", str)
        clock.advanceMillis(2000)
        q.flush()
        assertEquals("late" to DropReason.EXPIRED, h.dropped.last())
        assertTrue("late" !in h.sent)
    }

    @Test
    fun queueOnlySubmitsCurrentUsersTasks() = runTest {
        var user: String? = "u1"
        val q = OfflineQueue(InMemoryKeyValueStore(), clock, NetworkMonitor()) { user }
        val h = Handler { _, _ -> AppResult.Success(1) }
        q.register(h)
        q.enqueue("like", "mine", str)
        user = "u2"
        assertTrue(q.flush()); assertTrue(h.sent.isEmpty())
        user = "u1"
        q.flush()
        assertEquals(listOf("mine"), h.sent)
    }

    @Test
    fun supersededTaskDoesNotRollBack() = runTest {
        val q = OfflineQueue(InMemoryKeyValueStore(), clock, NetworkMonitor())
        val h = Handler { p, _ ->
            if (p == "1") { q.enqueue("like", "0", str, mergeKey = "a"); AppResult.Failure(AppError.Http(400, "")) } else AppResult.Success(1)
        }
        q.register(h)
        q.enqueue("like", "1", str, mergeKey = "a")
        q.flush()
        assertEquals(listOf("1", "0"), h.sent)
        assertTrue(h.dropped.isEmpty())
    }

    // ---------------------------------------------------------------- 系统状态

    @Test
    fun systemStateIsDispatched() {
        val system = FakeSystemService()
        val core = CoreGraph.forTest(systemService = system)
        val stop = core.observeSystem()
        assertEquals(NetworkType.WIFI, core.network.type.value)
        system.emit(SystemState(network = NetworkType.NONE))
        assertEquals(false, core.network.isOnline)
        system.emit(SystemState(dark = true, language = "en-US", fontScale = 2f))
        assertTrue(core.theme.isDark.value)
        assertEquals("en", core.i18n.language.value.tag)
        assertEquals(1.3f, core.theme.fontScale.value)
        core.i18n.select(com.carai.app.core.i18n.AppLanguage.ZH_HANS)
        stop()
        system.emit(SystemState(network = NetworkType.WIFI))
        assertEquals(false, core.network.isOnline)
    }
}
