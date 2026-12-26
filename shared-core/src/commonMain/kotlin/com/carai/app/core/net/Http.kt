package com.carai.app.core.net

import com.carai.app.core.util.Ids

/** HTTP 方法。原生引擎（OkHttp / Alamofire / 鸿蒙 http）全部支持 */
enum class HttpMethod { GET, POST, PUT, DELETE, PATCH, HEAD }

/** 上传 / 下载进度。total 未知时为 -1 */
data class TransferProgress(val bytes: Long, val total: Long) {
    val fraction: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/** multipart/form-data 的一个部分：普通字段或本地文件 */
class MultipartPart private constructor(
    val name: String,
    val value: String?,
    val filePath: String?,
    val fileName: String?,
    val contentType: String?,
) {
    val isFile: Boolean get() = filePath != null

    companion object {
        fun field(name: String, value: String) = MultipartPart(name, value, null, null, null)

        fun file(
            name: String,
            filePath: String,
            fileName: String = filePath.substringAfterLast('/'),
            contentType: String = "application/octet-stream",
        ) = MultipartPart(name, null, filePath, fileName, contentType)
    }
}

/** 边收边处理响应体，由 [HttpClient.sse] 和断点续传下载填写，不要手写 */
class BodySink(
    /** 下载：接着写 [HttpRequest.downloadTo] 的位置；服务端没有按这个位置返回时从头写。null = 普通下载 */
    val appendFrom: Long? = null,
    /** 即将收到响应体时回调；非 2xx 不回调（鸿蒙拿不到状态码，都会回调） */
    val onHeaders: (Map<String, String>) -> Unit = {},
    /** 不为空时响应体分段交给它，[HttpResponse.body] 为空；非 2xx 的内容仍在 body 里 */
    val onChunk: ((ByteArray) -> Unit)? = null,
)

/**
 * 一次 HTTP 请求。三种形态共用同一条拦截器链：
 * - 普通请求：[body]
 * - 上传：[multipart] 非空（multipart/form-data，文件从本地路径读取）
 * - 下载：[downloadTo] 非空（响应体直接写入该文件，响应的 body 为空，[HttpResponse.savedPath] 为文件路径）
 */
class HttpRequest(
    val method: HttpMethod,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** 原始请求体；GET 时忽略 */
    val body: ByteArray? = null,
    val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
    val multipart: List<MultipartPart>? = null,
    val downloadTo: String? = null,
    /** 上传 / 下载进度回调（在 Kuikly 线程回调） */
    val onProgress: ((TransferProgress) -> Unit)? = null,
    /** 请求 ID：日志关联、取消原生请求用 */
    val id: String = Ids.short(),
    /** 证书配置，由 [HostRulesInterceptor] 按域名填入，不要手写 */
    val tls: TlsTrust? = null,
    val sink: BodySink? = null,
) {
    /** 重试、换令牌后重发时 [id] 不变，用次数区分；[newBuilder] 出来的请求共用同一个计数 */
    private class SendCounter(var value: Int = 0)

    private var sends = SendCounter()

    /** 每次真正发出前调用，返回 `id` 或 `id#2`、`id#3`…，日志里唯一 */
    internal fun nextSendKey(): String = (++sends.value).let { if (it == 1) id else "$id#$it" }

    val isUpload: Boolean get() = multipart != null
    val isDownload: Boolean get() = downloadTo != null

    fun newBuilder(): Builder = Builder(this)

    class Builder internal constructor(private val src: HttpRequest) {
        var method: HttpMethod = src.method
        var url: String = src.url
        val headers: MutableMap<String, String> = src.headers.toMutableMap()
        var body: ByteArray? = src.body
        var timeoutSeconds: Int = src.timeoutSeconds
        internal var tls: TlsTrust? = src.tls

        fun header(name: String, value: String) = apply { headers[name] = value }
        fun removeHeader(name: String) = apply { headers.remove(name) }
        fun url(value: String) = apply { url = value }
        fun build() = HttpRequest(method, url, headers.toMap(), body, timeoutSeconds, src.multipart, src.downloadTo, src.onProgress, src.id, tls, src.sink)
            .also { it.sends = src.sends }
    }

    override fun toString(): String = "$method $url" + when {
        isUpload -> " [upload ${multipart!!.size} parts]"
        isDownload -> " [download → $downloadTo]"
        sink != null -> " [stream]"
        else -> ""
    }

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 30
    }
}

class HttpResponse(
    val status: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
    /** 下载请求：文件保存路径 */
    val savedPath: String? = null,
) {
    val isSuccessful: Boolean get() = status in 200..299

    fun bodyAsText(): String = body.decodeToString()

    /** header 名大小写不敏感 */
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    override fun toString(): String = "HTTP $status (${body.size} bytes${savedPath?.let { ", saved $it" } ?: ""})"
}

/**
 * 传输层失败（连不上、超时、证书、文件读写失败等），HTTP 非 2xx 不属于此类。
 * [retryable] false：重试也不会成功（证书不受信任）
 */
class NetworkException(message: String, cause: Throwable? = null, val retryable: Boolean = true) : Exception(message, cause)

/**
 * 网络引擎（SPI）。shared-core 不关心底层实现：
 * - 生产：uikit 的 NativeHttpEngine → 原生 KRHttpModule（Android OkHttp / iOS Alamofire / 鸿蒙 @kit.NetworkKit）
 * - 单测 / 离线：[MockHttpEngine]
 *
 * 约定：
 * - 传输失败抛 [NetworkException]；只要拿到 HTTP 响应（包括 4xx/5xx）就正常返回
 * - 根据 [HttpRequest.isUpload] / [HttpRequest.isDownload] 走对应通道
 * - 协程取消时必须取消底层请求
 */
interface HttpEngine {
    suspend fun execute(request: HttpRequest): HttpResponse
}
