package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.getOrNull
import com.carai.app.core.router.RouteParams
import com.carai.app.core.trace.SpanStatus
import com.carai.app.core.trace.Trace
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.feedback.FeedbackDraft
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 社区打开帖子详情：从点击到请求都记在同一次操作里 */
class OpenPostTraceTest {
    private val backend = FaultyBackend()
    private val events = MemoryTrackerProvider()
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend, trackerProvider = events), AppConfig(useMockApi = false)).apply {
        onAppStart(GuardPages("login", "agreement", "bind"))
        sessionManager.login(Session("secret-token", user = User("u1", "小李")))
    }
    private val tracer get() = graph.core.tracer

    /** 和 BasePage 一样：点击时开始，页面按参数里的 id 接上 */
    private fun TestScope.open(id: String): Pair<Trace, CoroutineScope> {
        val trace = tracer.resume(graph.core.router.openParams("post_detail").getValue(RouteParams.TRACE).toString())!!
        val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob() + trace)
        graph.community.postDetailViewModel(id, scope)
        return trace to scope
    }

    @Test
    fun twoPostsAndALeftPage() = runTest {
        val slow = backend.holdRequest("/posts/recommend-1", times = 2)
        val (first, firstScope) = open("recommend-1")
        val (second, _) = open("recommend-2")
        runCurrent()
        second.end()
        // 离开页面时先结束操作、协程随后才取消，没有结果的请求也要留下
        first.end(SpanStatus.CANCELLED)
        firstScope.cancel()
        runCurrent()
        slow.release()

        val (b, a) = tracer.records.value
        assertEquals(listOf(second.id, first.id), listOf(b.traceId, a.traceId))
        assertTrue(b.spans.isNotEmpty() && b.spans.all { it.status == SpanStatus.OK })
        assertTrue(a.spans.isNotEmpty() && a.spans.all { it.status == SpanStatus.PENDING }, "${a.spans}")
        assertTrue("GET /v1/posts/{id}" in b.spans.map { it.name }, "${b.spans.map { it.name }}")
    }

    @Test
    fun nothingIsReportedBeforeConsentAndReportsHaveNoPrivateData() = runTest {
        graph.remoteConfig.override("trace_percent", "100")
        open("recommend-1").also { runCurrent() }.first.end()
        assertTrue(events.events.none { it.name == "perf_trace" })
        graph.agreements.accept(Agreements.PRIVACY)
        val (trace, _) = open("recommend-1")
        runCurrent()
        trace.end()
        val event = assertNotNull(events.events.singleOrNull { it.name == "perf_trace" })
        assertEquals(trace.id, event.params["trace_id"])
        assertTrue(listOf("secret-token", "u1", "recommend-1", "http").none { it in event.params.values.joinToString() }, "${event.params}")
    }

    /** 用户反馈里带着最近几次操作的 id，服务端据此找到对应的请求 */
    @Test
    fun feedbackCarriesTheTraceId() = runTest {
        val id = open("recommend-1").also { runCurrent() }.first.also { it.end(SpanStatus.ERROR) }.id
        var sent = ""
        val vm = graph.user.feedbackViewModel("", backgroundScope)
        vm.edit(FeedbackDraft(content = "帖子打不开，一直转圈"))
        backend.onRequest = { if (it.url.endsWith("/feedback")) sent = it.body?.decodeToString().orEmpty() }
        assertNotNull(vm.submit(emptyList(), withDevice = true, withLogs = false).getOrNull())
        assertTrue(id in sent, sent)
        assertNotNull(vm.submit(emptyList(), withDevice = false, withLogs = false).getOrNull())
        assertTrue(id !in sent, "没同意附带设备信息就不带")
    }
}
