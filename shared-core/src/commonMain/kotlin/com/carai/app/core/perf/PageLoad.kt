package com.carai.app.core.perf

import com.carai.app.core.trace.SpanStatus
import com.carai.app.core.trace.Trace
import kotlinx.coroutines.CompletableDeferred

/** 页面打开的结果。骨架屏、转圈不算任何一种 */
enum class PageOutcome { CONTENT, EMPTY, ERROR, /** 还没出内容就离开了 */ LEFT, /** 一帧都没画出来就离开了 */ BLANK }

/**
 * 一次页面打开，从创建到用户看见内容。由 BasePage 创建，`StateView`、分页列表自动汇报；自己画加载状态的页面调 [loading] / [shown]。
 *
 * 页面上有几块各自加载时：任何一块出了内容就算 [PageOutcome.CONTENT]；都没有内容才算空或失败。
 * 第一帧时没有任何一块在加载，说明页面本来就不用等数据，第一帧就是内容。
 */
class PageLoad(private val page: String, private val perf: PerfMonitor, val trace: Trace) {
    val images = ImageStats(page, perf)
    private val startMs = perf.now()
    private val bridgeStart = perf.bridge.now
    private val done = CompletableDeferred<PageOutcome>()
    private var interactive = false
    /** 正在加载的块 */
    private var waiting = setOf<Any>()
    private var fallback: PageOutcome? = null
    private var framed = false

    var outcome: PageOutcome? = null
        private set
    val finished: Boolean get() = outcome != null

    /** [block] 标识是哪一块，同一块重复调用没有影响 */
    fun loading(block: Any) { if (!finished) waiting = waiting + block }

    fun shown(block: Any, result: PageOutcome) {
        if (finished) return
        waiting = waiting - block
        // 有一块是空的、另一块失败：按空算，页面本身是可用的
        if (fallback != PageOutcome.EMPTY) fallback = result
        if (result == PageOutcome.CONTENT || waiting.isEmpty() && framed) finish(result.takeIf { it == PageOutcome.CONTENT } ?: fallback!!)
    }

    /** 某一块被移除了，不再等它 */
    fun gone(block: Any) {
        waiting = waiting - block
        if (!finished && framed && waiting.isEmpty()) fallback?.let(::finish)
    }

    /** 第一帧画完，只有第一次有效 */
    fun firstFrame() {
        if (framed) return
        framed = true
        perf.record(PerfMonitor.PAGE, perf.now() - startMs, mapOf("page" to page))
        if (!finished && waiting.isEmpty()) finish(fallback ?: PageOutcome.CONTENT)
    }

    fun left() {
        images.flush()
        if (!finished) finish(if (framed) PageOutcome.LEFT else PageOutcome.BLANK)
    }

    /** 内容出来以后界面不再卡顿、点击有反应的时刻，由 BasePage 判断；没有内容的页面不统计 */
    suspend fun interactiveAfter(settle: suspend () -> Unit) {
        val result = done.await()
        if (interactive || result != PageOutcome.CONTENT && result != PageOutcome.EMPTY) return
        settle()
        interactive = true
        perf.record(PerfMonitor.INTERACTIVE, perf.now() - startMs, mapOf("page" to page))
    }

    private fun finish(result: PageOutcome) {
        outcome = result
        waiting = emptySet()
        val bridge = perf.bridge.now - bridgeStart
        perf.record(PerfMonitor.CONTENT, perf.now() - startMs, mapOf("page" to page, "result" to result.name.lowercase(), "bridge_calls" to bridge.calls, "bridge_sync_ms" to bridge.syncMicros / 1000))
        trace.end(when (result) { PageOutcome.CONTENT, PageOutcome.EMPTY -> SpanStatus.OK; PageOutcome.ERROR -> SpanStatus.ERROR; PageOutcome.LEFT, PageOutcome.BLANK -> SpanStatus.CANCELLED })
        done.complete(result)
    }
}
