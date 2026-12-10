package com.carai.app.ui.platform

import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.NetworkException
import com.tencent.kuikly.core.module.NetworkModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 基于 Kuikly NetworkModule 的 HTTP 引擎：请求由各端原生网络栈执行
 * （取决于宿主的 Kuikly 网络适配：Android 默认 HttpURLConnection、iOS NSURLSession、鸿蒙 rcp/http）。
 *
 * - 使用 httpRequestBinary：请求 / 响应体都是原始字节，拿得到状态码和响应头
 * - Kuikly 只支持 GET / POST：PUT / DELETE / PATCH 以 POST 发送并带 `X-HTTP-Method-Override`
 * - 必须在 Kuikly 线程调用（页面里的 Compose 协程默认就在 Kuikly 线程）
 */
class KuiklyHttpEngine : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        val timeoutMs = (request.timeoutSeconds + 10) * 1000L
        // 兜底超时：原生层异常未回调时避免协程永远挂起
        return withTimeoutOrNull(timeoutMs) { send(request) }
            ?: throw NetworkException("请求超时（${request.timeoutSeconds}s）：${request.url}")
    }

    private suspend fun send(request: HttpRequest): HttpResponse = suspendCancellableCoroutine { cont ->
        val module = KuiklyPlatform.module<NetworkModule>(NetworkModule.MODULE_NAME)
        val isPost = request.method != HttpMethod.GET
        val headers = JSONObject().apply {
            request.headers.forEach { (k, v) -> put(k, v) }
            if (request.method != HttpMethod.GET && request.method != HttpMethod.POST) {
                put("X-HTTP-Method-Override", request.method.name)
            }
        }
        module.httpRequestBinary(
            url = request.url,
            isPost = isPost,
            bytes = request.body ?: ByteArray(0),
            param = null,
            headers = headers,
            timeout = request.timeoutSeconds,
        ) { data, success, errorMsg, response ->
            if (!cont.isActive) return@httpRequestBinary
            val status = response.statusCode ?: 0
            if (!success && status <= 0) {
                cont.resumeWithException(NetworkException(errorMsg.ifBlank { "网络请求失败" }))
                return@httpRequestBinary
            }
            val responseHeaders = HashMap<String, String>()
            val fields = response.headerFields
            fields.keySet().forEach { key -> responseHeaders[key] = fields.optString(key) }
            cont.resume(HttpResponse(status, responseHeaders, data))
        }
    }
}
