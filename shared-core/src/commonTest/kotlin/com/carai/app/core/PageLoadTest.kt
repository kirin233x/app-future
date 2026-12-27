package com.carai.app.core

import com.carai.app.core.perf.PageLoad
import com.carai.app.core.perf.PageOutcome
import com.carai.app.core.perf.PerfMonitor
import com.carai.app.core.time.FixedClock
import com.carai.app.core.trace.SpanStatus
import com.carai.app.core.trace.Tracer
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** 页面什么时候算打开完成 */
class PageLoadTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val perf = PerfMonitor(clock) { _, _ -> }
    private val tracer = Tracer(clock) { }
    private val load = PageLoad("post_detail", perf, tracer.start("open"))
    private fun content() = perf.records.value.filter { it.name == PerfMonitor.CONTENT }

    @Test
    fun skeletonIsNotContent() {
        load.loading("post")
        clock.advanceMillis(50)
        load.firstFrame()
        assertEquals(emptyList(), content())
        clock.advanceMillis(400)
        load.shown("post", PageOutcome.CONTENT)
        // 重组会反复汇报
        load.shown("post", PageOutcome.CONTENT)
        load.firstFrame()
        load.left()
        assertEquals(listOf(50L, 450L), perf.records.value.map { it.durationMs })
        assertEquals("content", content().single().params["result"])
        assertEquals(SpanStatus.OK, tracer.records.value.single().status)
    }

    @Test
    fun staticPageIsReadyAtTheFirstFrame() {
        load.firstFrame()
        assertEquals(PageOutcome.CONTENT, load.outcome)
    }

    @Test
    fun oneBlockIsEnoughForContent() {
        load.loading("banner"); load.loading("list"); load.firstFrame()
        load.shown("banner", PageOutcome.ERROR)
        assertEquals(null, load.outcome, "列表还在加载")
        load.shown("list", PageOutcome.CONTENT)
        assertEquals(PageOutcome.CONTENT, load.outcome)
    }

    @Test
    fun emptyErrorAndLeaving() {
        load.loading("a"); load.loading("b"); load.firstFrame()
        load.shown("a", PageOutcome.EMPTY)
        load.gone("b")
        assertEquals(PageOutcome.EMPTY, load.outcome)

        val failed = PageLoad("p", perf, tracer.start("open"))
        failed.loading("a"); failed.firstFrame(); failed.shown("a", PageOutcome.ERROR)
        assertEquals(SpanStatus.ERROR, tracer.records.value.last().status)

        val left = PageLoad("p", perf, tracer.start("open"))
        left.loading("a"); left.firstFrame(); left.left(); left.shown("a", PageOutcome.CONTENT)
        assertEquals(listOf("empty", "error", "left"), content().map { it.params["result"] })
        assertEquals(SpanStatus.CANCELLED, tracer.records.value.last().status)
    }
}
