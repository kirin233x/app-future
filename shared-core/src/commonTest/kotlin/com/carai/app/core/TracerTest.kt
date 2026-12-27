package com.carai.app.core

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.await
import com.carai.app.core.mask.Masker
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.time.FixedClock
import com.carai.app.core.trace.SpanStatus
import com.carai.app.core.trace.TraceInterceptor
import com.carai.app.core.trace.Tracer
import com.carai.app.core.trace.span
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TracerTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val reports = mutableListOf<Map<String, Any?>>()
    private val tracer = Tracer(clock, Random(1)) { reports += it }.apply { samplePercent = { 100 }; allowed = { true } }
    private val headers = mutableListOf<String?>()
    private var status = 200
    private val http = HttpClient(
        MockHttpEngine().on(null, "/") { r -> headers += r.headers["traceparent"]; delay(10); MockHttpEngine.json(status, "{}") },
        HttpConfig("https://api.example.com"),
        listOf(RetryInterceptor(), TraceInterceptor { "api.example.com" in it }),
    )

    /** 同时点开两个帖子：各自的请求只记到自己名下 */
    @Test
    fun concurrentOperationsDoNotMix() = runTest {
        val traces = listOf("1001", "1002").map { id -> tracer.start("open $id").also { t -> launch(t) { http.requestText(HttpMethod.GET, "/posts/$id?token=abc"); t.end() } } }
        testScheduler.advanceUntilIdle()
        assertEquals(traces.map { it.id }.toSet(), tracer.records.value.map { it.traceId }.toSet())
        tracer.records.value.forEach { r -> assertEquals(listOf("GET /posts/{id}"), r.spans.map { it.name }) }
        assertEquals(2, headers.toSet().size)
        traces.forEach { t -> assertTrue(headers.any { t.id in it!! }) }
    }

    /** 重试的每一次都单独记录，服务端收到的 span 也不同 */
    @Test
    fun everyRetryIsASpan() = runTest {
        status = 503
        val trace = tracer.start("open")
        withContext(trace) { http.requestText(HttpMethod.GET, "/a") }
        trace.end(SpanStatus.ERROR)
        val r = tracer.records.value.single()
        assertEquals(3, r.spans.size)
        assertEquals(3, headers.toSet().size)
        assertTrue(r.spans.all { it.status == SpanStatus.ERROR && it.params["status"] == 503 })
        assertEquals(SpanStatus.ERROR, r.status)
    }

    @Test
    fun cancelledStepsAreClosed() = runTest {
        val trace = tracer.start("open")
        val job = launch(trace) { http.requestText(HttpMethod.GET, "/a") }
        runCurrent()
        job.cancelAndJoin()
        trace.end(SpanStatus.CANCELLED)
        trace.end()
        assertEquals(SpanStatus.CANCELLED, tracer.records.value.single().status, "只认第一次")
        assertEquals(SpanStatus.CANCELLED, tracer.records.value.single().spans.single().status)
    }

    @Test
    fun nativeCallsAndNesting() = runTest {
        val channel = FakeNativeChannel().onAsync("KRScanModule.scan") { _, emit -> emit("""{"ok":false,"code":"cancelled"}""") }
        val trace = tracer.start("scan")
        withContext(trace) { span("outer") { channel.await("KRScanModule", "scan") } }
        trace.end()
        val (outer, inner) = tracer.records.value.single().spans
        assertEquals("KRScanModule.scan", inner.name)
        assertEquals(outer.spanId, inner.parentId)
        assertEquals(SpanStatus.ERROR, inner.status)
    }

    /** 结束以后（页面已经打开）再发的请求不算进来，也不带 id */
    @Test
    fun nothingIsAddedAfterTheEnd() = runTest {
        val trace = tracer.start("open")
        val scope = CoroutineScope(coroutineContext + trace)
        trace.end()
        scope.launch { http.requestText(HttpMethod.GET, "/a") }.join()
        assertTrue(tracer.records.value.single().spans.isEmpty())
        assertEquals(listOf<String?>(null), headers)
    }

    @Test
    fun nothingLeavesThePhoneWithoutConsentOrSampling() = runTest {
        suspend fun run(url: String = "/a") = tracer.start("open").let { withContext(it) { http.requestText(HttpMethod.GET, url) }; it.end() }
        tracer.allowed = { false }
        run()
        tracer.allowed = { true }
        tracer.samplePercent = { 0 }
        run()
        assertTrue(reports.isEmpty())
        tracer.samplePercent = { 100 }
        run("https://picsum.photos/1.png")
        assertEquals(listOf<String?>(null, null, null), headers, "第三方收不到")
        assertEquals(1, reports.size)
    }

    @Test
    fun unfinishedOperationsAreBounded() {
        val first = tracer.start("open")
        assertNotNull(tracer.resume(first.id))
        clock.advanceMillis(Tracer.MAX_WAIT_MS + 1)
        assertNull(tracer.resume(first.id), "过了很久才打开的页面算另一次")
        repeat(Tracer.MAX_LIVE + 100) { tracer.start("open") }
        assertTrue(first.ended)
        assertEquals(Tracer.MAX_RECORDS, tracer.records.value.size)
        assertNull(tracer.resume("00000000000000000000000000000000"))
        repeat(2_000) { tracer.start("x").id.let { assertEquals(it, Masker.maskText(it)) } }
    }
}
