package com.carai.app.domain.support

import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.NetworkException
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * 能控制先后顺序和故障的后端，数据来自 [MockApi]。只在测试源集里，正式包没有这段代码。
 * 用 `MockApi` 就够的测试不需要它；原生通道的故障用 `FakeNativeChannel`（不登记处理函数 = 没有回调）。
 * ```
 * val backend = FaultyBackend()
 * val late = backend.holdResponse("GET /vehicles")   // 服务器已经处理，结果卡在路上
 * …发起旧操作、再发起新操作…
 * late.release()                                     // 旧结果这时才到
 * ```
 * `match` 是「方法 路径」的一部分，如 `POST /vehicles/xx/commands`。
 */
class FaultyBackend(private val backend: HttpEngine = MockApi.install(MockHttpEngine(), SystemClock)) : HttpEngine {
    /** 发出过的请求 */
    val requests = mutableListOf<String>()
    /** 检查请求内容用 */
    var onRequest: (HttpRequest) -> Unit = {}
    /** 还没有结果就被取消的请求 */
    val cancelled = mutableListOf<String>()

    private var rules = listOf<Rule>()

    private class Rule(val match: String, var times: Int, val run: suspend (send: suspend () -> HttpResponse) -> HttpResponse)

    /** 卡住的请求；[stop] 之后新的请求不再被卡住，[release] 放行已经卡住的 */
    inner class Gate internal constructor(private val open: CompletableDeferred<Unit>) {
        internal lateinit var stopRule: () -> Unit
        fun stop() = stopRule()
        fun release() { stopRule(); open.complete(Unit) }
    }

    /** 请求还没到服务器就卡住：放行后服务器才处理。一直不 [Gate.release] = 服务器没有响应 */
    fun holdRequest(match: String, times: Int = Int.MAX_VALUE) = hold(match, times) { open, send -> open.await(); send() }

    /** 服务器当场处理，响应卡在路上：放行后到达的是旧数据 */
    fun holdResponse(match: String, times: Int = Int.MAX_VALUE) = hold(match, times) { open, send -> send().also { open.await() } }

    /** 传输失败（断网、超时） */
    fun fail(match: String, times: Int = Int.MAX_VALUE, message: String = "timeout"): () -> Unit = add(match, times) { throw NetworkException(message) }

    /** 服务器已经处理了，回复丢在路上 */
    fun loseReply(match: String, times: Int = Int.MAX_VALUE): () -> Unit = add(match, times) { send -> send(); throw NetworkException("reply lost") }

    /** 直接返回 [status] 和 [body]，不经过服务器 */
    fun reply(match: String, status: Int, body: String = "{}", times: Int = Int.MAX_VALUE): () -> Unit = add(match, times) { MockHttpEngine.json(status, body) }

    private fun hold(match: String, times: Int, run: suspend (open: CompletableDeferred<Unit>, send: suspend () -> HttpResponse) -> HttpResponse): Gate {
        val open = CompletableDeferred<Unit>()
        return Gate(open).also { it.stopRule = add(match, times) { send -> run(open, send) } }
    }

    private fun add(match: String, times: Int, run: suspend (send: suspend () -> HttpResponse) -> HttpResponse): () -> Unit {
        val rule = Rule(match, times, run)
        rules = rules + rule
        return { rules = rules - rule }
    }

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val name = "${request.method} ${request.url.substringAfter("://").substringAfter('/').substringAfter('/').let { "/$it" }}"
        requests += name
        onRequest(request)
        val rule = rules.firstOrNull { it.times > 0 && it.match in name } ?: return backend.execute(request)
        rule.times--
        try {
            return rule.run { backend.execute(request) }
        } catch (e: CancellationException) {
            cancelled += name
            throw e
        }
    }
}
