package com.carai.app.core.net

/**
 * HTTP 方法。
 * ⚠️ 当前生产引擎（KuiklyHttpEngine → Kuikly NetworkModule）只支持 GET / POST；
 * PUT / DELETE / PATCH 会以 POST 发送，并带上 `X-HTTP-Method-Override: <方法>` 头（服务端需支持）。
 */
enum class HttpMethod { GET, POST, PUT, DELETE, PATCH }

class HttpRequest(
    val method: HttpMethod,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** 原始请求体；GET 时忽略 */
    val body: ByteArray? = null,
    val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
) {
    fun newBuilder(): Builder = Builder(method, url, headers.toMutableMap(), body, timeoutSeconds)

    class Builder internal constructor(
        var method: HttpMethod,
        var url: String,
        val headers: MutableMap<String, String>,
        var body: ByteArray?,
        var timeoutSeconds: Int,
    ) {
        fun header(name: String, value: String) = apply { headers[name] = value }
        fun removeHeader(name: String) = apply { headers.remove(name) }
        fun build() = HttpRequest(method, url, headers.toMap(), body, timeoutSeconds)
    }

    override fun toString(): String = "$method $url"

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 30
    }
}

class HttpResponse(
    val status: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    val isSuccessful: Boolean get() = status in 200..299

    fun bodyAsText(): String = body.decodeToString()

    /** header 名大小写不敏感 */
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    override fun toString(): String = "HTTP $status (${body.size} bytes)"
}

/** 传输层失败（连不上、超时、证书等），HTTP 非 2xx 不属于此类 */
class NetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 平台网络引擎（SPI）。shared-core 不关心底层实现：
 * - 生产：shared-ui-kuikly 的 KuiklyHttpEngine（各端由 Kuikly 渲染层的 NetworkModule 发请求）
 * - 单测 / 离线：[MockHttpEngine]
 *
 * 约定：传输失败抛 [NetworkException]；只要拿到 HTTP 响应（包括 4xx/5xx）就正常返回。
 */
interface HttpEngine {
    suspend fun execute(request: HttpRequest): HttpResponse
}
