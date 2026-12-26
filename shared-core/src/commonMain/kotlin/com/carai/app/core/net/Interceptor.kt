package com.carai.app.core.net

import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * 拦截器（责任链，与 OkHttp 同构）：鉴权头、日志、重试、埋点、Mock 都通过它扩展，不要改 HttpClient。
 */
fun interface Interceptor {
    suspend fun intercept(chain: Chain): HttpResponse

    interface Chain {
        val request: HttpRequest
        suspend fun proceed(request: HttpRequest): HttpResponse
    }
}

internal class RealChain(
    private val interceptors: List<Interceptor>,
    private val index: Int,
    override val request: HttpRequest,
    private val engine: HttpEngine,
) : Interceptor.Chain {
    override suspend fun proceed(request: HttpRequest): HttpResponse =
        if (index >= interceptors.size) {
            engine.execute(request)
        } else {
            interceptors[index].intercept(RealChain(interceptors, index + 1, request, engine))
        }
}

/** 统一加请求头（如 App 版本、平台、traceId）。provider 每次请求都会调用，可返回动态值。 */
class HeadersInterceptor(private val provider: () -> Map<String, String>) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val builder = chain.request.newBuilder()
        provider().forEach { (k, v) -> if (!chain.request.headers.containsKey(k)) builder.header(k, v) }
        return chain.proceed(builder.build())
    }
}

/** 幂等键请求头：服务端对同一个键只执行一次，带了它的写请求才能安全重试 */
const val IDEMPOTENCY_KEY_HEADER = "Idempotency-Key"

/**
 * 失败重试：只重试传输层异常和 5xx，指数退避 + 随机抖动（避免服务恢复时所有客户端同时涌入）。
 * 默认只重试 GET 和带 [IDEMPOTENCY_KEY_HEADER] 的写请求；断网期间的写操作用 OfflineQueue，不要靠加大重试次数。
 */
class RetryInterceptor(
    private val maxRetries: Int = 2,
    private val initialDelayMs: Long = 300,
    private val retryPost: Boolean = false,
    private val random: Random = Random.Default,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        // 上传不重试（文件可能很大）；流式响应可能已经用掉一部分，断点续传自己会接着下
        val retryable = !req.isUpload && req.sink == null && (req.method == HttpMethod.GET || retryPost || IDEMPOTENCY_KEY_HEADER in req.headers)
        var attempt = 0
        while (true) {
            try {
                val res = chain.proceed(req)
                if (!retryable || res.status < 500 || attempt >= maxRetries) return res
            } catch (e: NetworkException) {
                if (!retryable || !e.retryable || attempt >= maxRetries) throw e
            }
            delay(Backoff.delayMs(attempt++, initialDelayMs, random = random))
        }
    }
}

/** 退避时长：base、2×base、4×base…，封顶 [maxMs]，再减去最多 20% 的随机量 */
object Backoff {
    fun delayMs(attempt: Int, baseMs: Long, maxMs: Long = 300_000, random: Random = Random.Default): Long {
        val full = (baseMs shl attempt.coerceIn(0, 20)).coerceIn(0, maxMs)
        return full - (full * 0.2 * random.nextDouble()).toLong()
    }
}

/** 调试用：[NetworkMonitor.simulateOffline] 打开后所有请求按断网失败（Mock 引擎不走真实网络，只能这样验证离线表现） */
class OfflineSimulator(private val monitor: NetworkMonitor, private val engine: HttpEngine) : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        if (monitor.simulated) throw NetworkException("simulated offline")
        return engine.execute(request)
    }
}
