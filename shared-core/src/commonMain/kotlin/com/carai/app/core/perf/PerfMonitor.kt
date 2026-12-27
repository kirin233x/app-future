package com.carai.app.core.perf

import com.carai.app.core.log.Logger
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PerfRecord(val name: String, val durationMs: Long, val params: Map<String, Any?>, val timeMs: Long)

/** 一次计时。[mark] 记录中间节点，[stop] 只有第一次有效 */
class PerfTrace internal constructor(private val monitor: PerfMonitor, private val name: String, private val startMs: Long) {
    private var marks: Map<String, Any?> = emptyMap()
    private var stopped = false

    fun mark(step: String) { marks = marks + ("${step}_ms" to monitor.now() - startMs) }

    fun stop(params: Map<String, Any?> = emptyMap()): Long {
        val cost = monitor.now() - startMs
        if (!stopped) {
            stopped = true
            monitor.record(name, cost, marks + params)
        }
        return cost
    }
}

/**
 * 性能监控：冷启动、页面打开、慢请求自动采集，业务关键路径用 [trace]。经埋点上报，用户未同意隐私协议时不会发出。
 * ```
 * val t = core.perf.trace("bind_vehicle"); ...; t.mark("ocr"); ...; t.stop()
 * ```
 * 掉帧、卡死、内存由原生 APM SDK 采集更准，这里不做。
 */
class PerfMonitor(private val clock: AppClock, val bridge: BridgeStats = BridgeStats(), private val report: (name: String, params: Map<String, Any?>) -> Unit) {
    private val log = Logger("Perf")
    private val _records = MutableStateFlow<List<PerfRecord>>(emptyList())
    /** 最近 100 条，调试面板查看 */
    val records: StateFlow<List<PerfRecord>> = _records.asStateFlow()

    private var launchMs = 0L

    /** 宿主传入的进程启动时刻；没有就不统计启动耗时 */
    fun onLaunch(processStartMs: Long) { launchMs = processStartMs }

    /** 首页首帧完成。只统计第一次；超过 1 分钟的是「进程先被推送等拉起、过后才打开界面」，不是冷启动 */
    fun onFirstScreen() {
        val start = launchMs
        if (start <= 0) return
        launchMs = 0
        val cost = now() - start
        if (cost in 0..60_000) record(STARTUP, cost)
    }

    fun trace(name: String) = PerfTrace(this, name, now())

    fun record(name: String, durationMs: Long, params: Map<String, Any?> = emptyMap()) {
        log.d("$name ${durationMs}ms $params")
        _records.value = (_records.value + PerfRecord(name, durationMs, params, now())).takeLast(100)
        report("perf_$name", params + ("duration" to durationMs))
    }

    internal fun now() = clock.nowMillis()

    companion object {
        const val STARTUP = "startup"
        const val STARTUP_TASK = "startup_task"
        const val PAGE = "page"
        const val CONTENT = "content"
        const val INTERACTIVE = "interactive"
        const val HTTP = "http"
        const val IMAGE = "image"
    }
}

/** 只上报慢请求与失败，正常请求量太大。放在重试之外：用户感受到的是重试后的总耗时 */
class PerfHttpInterceptor(private val perf: PerfMonitor, private val clock: AppClock, private val slowMs: Long = 3_000) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val r = chain.request
        // 上传下载、流式响应的耗时取决于内容多少
        if (r.multipart != null || r.downloadTo != null || r.sink != null) return chain.proceed(r)
        val start = clock.nowMillis()
        val response = chain.proceed(r)
        val cost = clock.nowMillis() - start
        if (cost >= slowMs || response.status >= 500) {
            perf.record(PerfMonitor.HTTP, cost, mapOf("api" to "${r.method.name} ${template(r.url)}", "status" to response.status))
        }
        return response
    }

    companion object {
        /** `/posts/123/comments?page=2` → `/posts/{id}/comments`：去掉参数和 id，避免统计维度爆炸、也不带出隐私 */
        fun template(url: String): String {
            val path = url.substringBefore('?').substringAfter("://").let { if ("://" in url) "/" + it.substringAfter('/', "") else url.substringBefore('?') }
            return path.split('/').joinToString("/") { s -> if (s.any(Char::isDigit) && !VERSION.matches(s)) "{id}" else s }
        }
        private val VERSION = Regex("^v[0-9]+$")
    }
}
