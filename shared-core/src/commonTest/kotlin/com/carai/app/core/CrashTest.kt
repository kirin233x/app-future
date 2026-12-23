package com.carai.app.core

import com.carai.app.core.crash.CrashHttpInterceptor
import com.carai.app.core.crash.CrashKind
import com.carai.app.core.crash.CrashRecord
import com.carai.app.core.crash.CrashReporter
import com.carai.app.core.crash.CrashSink
import com.carai.app.core.crash.FakeCrashUploader
import com.carai.app.core.crash.fingerprint
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CrashTest {
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
    private val kv = InMemoryKeyValueStore()
    private val files = InMemoryFileSystem()
    private val sunk = mutableListOf<CrashRecord>()
    private val sink = object : CrashSink { override fun report(record: CrashRecord) { sunk += record } }
    private fun reporter() = CrashReporter(kv, files, clock, sink) { mapOf("os" to "14") }

    @Test
    fun recordsAreMaskedMergedAndPersisted() {
        val c = reporter()
        c.setUser("user-13812345678")
        c.breadcrumb(CrashReporter.TYPE_CLICK, "call 13812345678")
        val e = IllegalStateException("phone 13812345678 failed")
        c.report(e, "submit"); c.report(e, "submit"); c.report(RuntimeException("other"))
        c.report(CancellationException("normal"))
        val saved = reporter().records.value
        assertEquals(2, saved.size)
        val r = saved[1]
        assertEquals(2, r.count)
        assertEquals("submit | phone 138****5678 failed", r.message)
        assertTrue("13812345678" !in r.dump(), r.dump())
        assertEquals("14", r.context["os"])
        assertEquals(12, r.context["user"]!!.length)
    }

    @Test
    fun nothingLeavesDeviceBeforeConsent() = runTest {
        val c = reporter()
        val up = FakeCrashUploader()
        c.uploader = up
        c.start(backgroundScope)
        c.report(RuntimeException("a"))
        advanceTimeBy(10_000)
        assertEquals(0, c.flush()); assertTrue(up.uploaded.isEmpty() && sunk.isEmpty())
        c.uploadEnabled = true
        advanceTimeBy(3_001)
        assertEquals(1, up.uploaded.size)
        // 已报过的不再报；同一问题再次发生会再报
        assertEquals(0, c.flush())
        repeat(2) { c.report(IllegalArgumentException("b")) }
        up.succeed = false
        assertEquals(0, c.flush())
        up.succeed = true
        assertEquals(1, c.flush()); assertEquals(2, up.uploaded.last().count)
        assertEquals(2, sunk.size)
    }

    @Test
    fun handlerKeepsScopeAlive() = runTest {
        val c = reporter()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + c.handler("page"))
        scope.launch { error("boom") }
        advanceUntilIdle()
        assertTrue(scope.isActive)
        assertEquals("coroutine", c.records.value.single().source)
    }

    @Test
    fun liveImportUsesTrailOfTheRightSession() {
        reporter().breadcrumb(CrashReporter.TYPE_PAGE, "order")
        val c = reporter()
        c.breadcrumb(CrashReporter.TYPE_PAGE, "main")
        fun drop(type: String, time: Long) = files.writeText(
            "${CrashReporter.nativeDir(files)}/$time.json",
            """{"source":"ohos","type":"$type","message":"$type","stack":"at $type","time":$time}""",
        )
        drop("Old", 999)
        drop("New", clock.nowMillis())
        c.importNative(live = true)
        val trails = c.records.value.associate { r -> r.type to r.breadcrumbs.map { it.message } }
        assertTrue("order" in trails.getValue("Old") && "main" !in trails.getValue("Old"))
        assertTrue("main" in trails.getValue("New"))
    }

    @Test
    fun nativeCrashGetsPreviousSessionTrail() {
        reporter().breadcrumb(CrashReporter.TYPE_PAGE, "order")
        files.writeText("${CrashReporter.nativeDir(files)}/1.json", """{"source":"android","type":"NullPointerException","message":"x","stack":"at a.b(C.kt:1)","time":999}""")
        files.writeText("${CrashReporter.nativeDir(files)}/2.json", "broken")
        val c = reporter()
        c.breadcrumb(CrashReporter.TYPE_PAGE, "main")
        c.importNative()
        val r = c.records.value.single()
        assertEquals(CrashKind.FATAL, r.kind); assertEquals(999, r.timeMillis)
        assertEquals(listOf("order"), r.breadcrumbs.map { it.message })
        assertTrue(files.list(CrashReporter.nativeDir(files)).isEmpty())
    }

    @Test
    fun nonFatalIsLimitedPerSession() {
        val c = reporter()
        repeat(200) { c.report(RuntimeException("loop")) }
        assertEquals(50, c.records.value.single().count)
    }

    @Test
    fun fingerprintIgnoresLineNumbersAndAddresses() {
        assertEquals(fingerprint("E", "E: a\n at x.Foo.bar(Foo.kt:12)"), fingerprint("E", "E: b\n at x.Foo.bar(Foo.kt:99)"))
        assertEquals(fingerprint("E", "0   shared  0x00000001 kfun:a + 12"), fingerprint("E", "0   shared  0x00000f02 kfun:a + 40"))
        assertNotEquals(fingerprint("E", " at x.Foo.a(F.kt:1)"), fingerprint("E", " at x.Foo.b(F.kt:1)"))
    }

    @Test
    fun httpBreadcrumbHasNoQuery() = runTest {
        val c = reporter()
        val http = HttpClient(com.carai.app.core.net.MockHttpEngine().on(null, "users") { HttpResponse(200, emptyMap(), ByteArray(0)) }, HttpConfig("https://x.test/v1"), listOf(CrashHttpInterceptor(c)))
        http.requestText(com.carai.app.core.net.HttpMethod.GET, "/users", mapOf("phone" to "secret"))
        c.report(RuntimeException("a"))
        assertEquals("GET v1/users 200", c.records.value.single().breadcrumbs.single().message)
    }
}
