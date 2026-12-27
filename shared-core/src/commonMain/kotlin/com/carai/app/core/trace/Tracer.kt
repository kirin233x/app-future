package com.carai.app.core.trace

import com.carai.app.core.log.Logger
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/** [PENDING]：操作结束时这一步还没有结果 */
enum class SpanStatus { OK, ERROR, CANCELLED, PENDING }

/** 一次操作里的一步：一次请求（重试各算一次）、一次原生调用。[params] 不能放令牌、VIN、正文、带参数的地址 */
data class SpanRecord(
    val spanId: String, val parentId: String, val name: String,
    val startMs: Long, val durationMs: Long, val status: SpanStatus, val params: Map<String, Any?>,
)

/** 已经结束的操作 */
data class TraceRecord(val traceId: String, val name: String, val startMs: Long, val durationMs: Long, val status: SpanStatus, val spans: List<SpanRecord>)

/**
 * 一次用户操作，从点击到看见结果。放进协程后，里面的请求和原生调用自动记到它名下：
 * ```
 * val trace = core.tracer.start("bind_vehicle")
 * scope.launch(trace) { …; trace.end() }
 * ```
 * [end] 只有第一次有效；结束之后发出的请求不再属于它。
 */
class Trace internal constructor(internal val tracer: Tracer, val id: String, val name: String, internal val startMs: Long) : AbstractCoroutineContextElement(Trace) {
    internal val rootSpan = tracer.spanId()
    /** 已经开始的步骤，没有结果的是 PENDING；结束后为 null */
    internal val spans = MutableStateFlow<List<SpanRecord>?>(emptyList())
    val ended: Boolean get() = spans.value == null

    fun end(status: SpanStatus = SpanStatus.OK) = tracer.end(this, status)

    companion object Key : CoroutineContext.Key<Trace>
}

/** 当前正在执行的一步，嵌套时作为下一步的上级 */
internal class ActiveSpan(val id: String) : AbstractCoroutineContextElement(ActiveSpan) {
    companion object Key : CoroutineContext.Key<ActiveSpan>
}

/**
 * 全链路追踪。只记录操作名、耗时、结果和去掉了参数的接口名；最近 [MAX_RECORDS] 次留在内存，重启就没有了。
 * 上报按 [samplePercent] 抽样，经埋点发出，用户未同意隐私协议时不发。
 */
class Tracer(private val clock: AppClock, private val random: Random = Random.Default, private val report: (Map<String, Any?>) -> Unit) {
    private val log = Logger("Trace")
    private val live = MutableStateFlow<List<Trace>>(emptyList())
    private val _records = MutableStateFlow<List<TraceRecord>>(emptyList())
    /** 最近结束的，最新的在最后 */
    val records: StateFlow<List<TraceRecord>> = _records.asStateFlow()

    /** 上报百分之几，0 = 不上报、也不把追踪 id 带给服务端 */
    var samplePercent: () -> Int = { 0 }
    /** 是否允许把数据发出手机（上报、把 id 带给自己的服务端），用户同意隐私协议后才是 true */
    var allowed: () -> Boolean = { false }

    fun start(name: String): Trace {
        val trace = Trace(this, traceId(), name, clock.nowMillis())
        val dropped = live.getAndUpdate { (it + trace).takeLast(MAX_LIVE) }.let { if (it.size < MAX_LIVE) emptyList() else it.take(it.size + 1 - MAX_LIVE) }
        // 没人结束的（页面没打开、流程中断）不能一直占着
        dropped.forEach { it.end(SpanStatus.CANCELLED) }
        return trace
    }

    /** 页面按参数里的 id 接上打开它的那次操作；只认本进程里还没结束的、[MAX_WAIT_MS] 以内的 */
    fun resume(id: String): Trace? = live.value.firstOrNull { it.id == id && clock.nowMillis() - it.startMs <= MAX_WAIT_MS }

    internal fun end(trace: Trace, status: SpanStatus) {
        val now = clock.nowMillis()
        val spans = trace.spans.getAndUpdate { null }?.map { if (it.status == SpanStatus.PENDING) it.copy(durationMs = now - it.startMs) else it } ?: return
        live.update { it - trace }
        val record = TraceRecord(trace.id, trace.name, trace.startMs, now - trace.startMs, status, spans)
        _records.update { (it + record).takeLast(MAX_RECORDS) }
        log.i("${trace.id} ${trace.name} ${record.durationMs}ms $status " + spans.joinToString { "${it.name}:${it.status}:${it.durationMs}ms" })
        if (allowed() && sampled(trace.id)) report(
            mapOf(
                "trace_id" to trace.id, "name" to trace.name, "duration" to record.durationMs, "status" to status.name.lowercase(),
                "spans" to spans.joinToString("|") { s -> listOf(s.spanId, s.parentId, s.name, s.startMs - trace.startMs, s.durationMs, s.status.name.lowercase(), s.params["status"] ?: "").joinToString(",") }.take(MAX_REPORT_CHARS),
            ),
        )
    }

    /** 抽样只看 id：同一次操作在客户端和服务端结论一致 */
    internal fun sampled(id: String) = id.takeLast(4).toInt(16) % 100 < samplePercent()

    internal fun begin(trace: Trace, span: SpanRecord) = trace.spans.update { if (it == null || it.size >= MAX_SPANS) it else it + span }

    internal fun done(trace: Trace, id: String, status: SpanStatus, params: Map<String, Any?>) {
        val now = clock.nowMillis()
        trace.spans.update { list -> list?.map { if (it.spanId == id) it.copy(durationMs = now - it.startMs, status = status, params = params) else it } }
    }

    internal fun nowMs() = clock.nowMillis()

    internal fun spanId(): String = hex(8)

    /** 避开连续 8 位数字：长数字会被日志脱敏当成手机号、卡号改掉 */
    private fun traceId(): String = generateSequence { hex(16) }.first { !LONG_NUMBER.containsMatchIn(it) }

    private fun hex(bytes: Int) = random.nextBytes(bytes).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    companion object {
        const val EVENT = "perf_trace"
        const val MAX_RECORDS = 50
        const val MAX_LIVE = 20
        const val MAX_SPANS = 50
        const val MAX_WAIT_MS = 60_000L
        const val MAX_REPORT_CHARS = 4_000
        private val LONG_NUMBER = Regex("[0-9]{8}")
    }
}

/** 把 [block] 记成当前操作里的一步；协程里没有操作时直接执行。[params] 从结果里取要记录的内容 */
suspend fun <T> span(name: String, params: (T) -> Map<String, Any?> = { emptyMap() }, failed: (T) -> Boolean = { false }, block: suspend (header: String?) -> T): T {
    val context = currentCoroutineContext()
    val trace = context[Trace]?.takeUnless { it.ended } ?: return block(null)
    val tracer = trace.tracer
    val id = tracer.spanId()
    tracer.begin(trace, SpanRecord(id, context[ActiveSpan]?.id ?: trace.rootSpan, name, tracer.nowMs(), 0, SpanStatus.PENDING, emptyMap()))
    fun done(status: SpanStatus, params: Map<String, Any?>) = tracer.done(trace, id, status, params)
    // W3C traceparent，最后一位表示客户端是否上报了这次操作
    val header = if (tracer.allowed() && tracer.samplePercent() > 0) "00-${trace.id}-$id-0${if (tracer.sampled(trace.id)) 1 else 0}" else null
    try {
        val result = withContext(ActiveSpan(id)) { block(header) }
        done(if (failed(result)) SpanStatus.ERROR else SpanStatus.OK, params(result))
        return result
    } catch (e: CancellationException) {
        done(SpanStatus.CANCELLED, emptyMap())
        throw e
    } catch (e: Throwable) {
        done(SpanStatus.ERROR, mapOf("error" to e::class.simpleName))
        throw e
    }
}
