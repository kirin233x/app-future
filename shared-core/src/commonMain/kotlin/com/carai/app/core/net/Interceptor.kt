package com.carai.app.core.net

import com.carai.app.core.log.Log
import com.carai.app.core.log.LogLevel
import com.carai.app.core.mask.Masker
import kotlinx.coroutines.delay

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

/** 请求日志。默认不打印 header（可能含 token），body 截断并自动脱敏（见 Masker）。 */
class LoggingInterceptor(
    private val level: LogLevel = LogLevel.DEBUG,
    private val logBody: Boolean = true,
    private val maxBodyChars: Int = 1000,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        Log.log(level, TAG, "--> $req" + bodyPreview(req.body))
        val response = try {
            chain.proceed(req)
        } catch (e: Throwable) {
            Log.w(TAG, "<-- FAILED $req: ${e.message}")
            throw e
        }
        Log.log(level, TAG, "<-- ${response.status} $req" + bodyPreview(response.body))
        return response
    }

    private fun bodyPreview(body: ByteArray?): String {
        if (!logBody || body == null || body.isEmpty()) return ""
        val text = Masker.maskText(maskJsonFields(body.decodeToString()))
        return "\n" + if (text.length > maxBodyChars) text.take(maxBodyChars) + "…(${text.length} chars)" else text
    }

    private fun maskJsonFields(text: String): String {
        val t = text.trimStart()
        if (!t.startsWith("{") && !t.startsWith("[")) return text
        return runCatching { Masker.maskJson(com.carai.app.core.json.AppJson.parseToJsonElement(text)).toString() }.getOrDefault(text)
    }

    private companion object {
        const val TAG = "Http"
    }
}

/**
 * 失败重试：只重试传输层异常和 5xx，指数退避。非幂等的 POST 默认不重试。
 */
class RetryInterceptor(
    private val maxRetries: Int = 2,
    private val initialDelayMs: Long = 300,
    private val retryPost: Boolean = false,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        // 上传不重试（文件可能很大）；下载是 GET，可以重试
        val retryable = !req.isUpload && (req.method == HttpMethod.GET || retryPost)
        var attempt = 0
        var wait = initialDelayMs
        while (true) {
            try {
                val res = chain.proceed(req)
                if (!retryable || res.status < 500 || attempt >= maxRetries) return res
            } catch (e: NetworkException) {
                if (!retryable || attempt >= maxRetries) throw e
            }
            attempt++
            delay(wait)
            wait *= 2
        }
    }
}
