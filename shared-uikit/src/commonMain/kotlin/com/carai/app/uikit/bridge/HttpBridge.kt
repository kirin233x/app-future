package com.carai.app.uikit.bridge

import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.NetworkException
import com.carai.app.core.net.TransferProgress
import com.carai.app.core.util.Codec
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 网络 Module，原生侧分别用各端主流网络库实现：
 * - Android: OkHttp      androidApp/.../module/KRHttpModule.kt
 * - iOS:     Alamofire   iosApp/iosApp/Modules/KRHttpModule.swift
 * - 鸿蒙:    @kit.NetworkKit http   ohosApp/.../modules/KRHttpModule.ets
 *
 * 协议
 * - `request`（异步，多次回调）参数：
 *   `{id, method, url, headers:{}, timeout(秒), bodyBase64?, multipart:[{name,value}|{name,filePath,fileName,contentType}]?, downloadTo?, progress:bool}`
 *   - multipart 非空 = 上传（multipart/form-data，文件由原生直接读取）
 *   - downloadTo 非空 = 下载（流式写入该路径，响应体不回传）
 *   回调事件：
 *   - `{event:"progress", bytes, total}`（total 未知为 -1）
 *   - `{event:"complete", status, headers:{}, bodyBase64, savedPath?}`
 *   - `{event:"error", code:"timeout|cancelled|io|network", message}`
 * - `cancel`（异步，无回调）参数 `{id}`
 */
class HttpModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME

    companion object {
        const val MODULE_NAME = "KRHttpModule"
    }
}

/** core [HttpEngine] 的原生实现：GET/POST/PUT/DELETE/PATCH/HEAD + 上传 + 下载 + 进度 + 取消 */
class NativeHttpEngine : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        // 兜底：原生异常未回调时避免协程永远挂起
        val timeoutMs = (request.timeoutSeconds + 10) * 1000L
        return withTimeoutOrNull(timeoutMs) { send(request) }
            ?: throw NetworkException("请求超时（${request.timeoutSeconds}s）")
    }

    private suspend fun send(request: HttpRequest): HttpResponse = suspendCancellableCoroutine { cont ->
        val module = KuiklyPlatform.module<HttpModule>(HttpModule.MODULE_NAME)
        val params = JSONObject().apply {
            put("id", request.id)
            put("method", request.method.name)
            put("url", request.url)
            put("headers", JSONObject().apply { request.headers.forEach { (k, v) -> put(k, v) } })
            put("timeout", request.timeoutSeconds)
            request.body?.let { put("bodyBase64", Codec.base64Encode(it)) }
            request.multipart?.let { parts ->
                put("multipart", JSONArray().apply {
                    parts.forEach { p ->
                        put(JSONObject().apply {
                            put("name", p.name)
                            p.value?.let { put("value", it) }
                            p.filePath?.let { put("filePath", it) }
                            p.fileName?.let { put("fileName", it) }
                            p.contentType?.let { put("contentType", it) }
                        })
                    }
                })
            }
            request.downloadTo?.let { put("downloadTo", it) }
            put("progress", request.onProgress != null)
        }
        val release = module.stream("request", params) { e ->
            when (e.optString("event")) {
                "progress" -> {
                    request.onProgress?.invoke(TransferProgress(e.optLong("bytes"), e.optLong("total", -1)))
                    false
                }
                "complete" -> {
                    if (cont.isActive) {
                        val headers = e.optJSONObject("headers")?.toStringMap() ?: emptyMap()
                        val body = e.optString("bodyBase64").let { if (it.isEmpty()) ByteArray(0) else Codec.base64Decode(it) }
                        val saved = e.optString("savedPath").ifBlank { null }
                        cont.resume(HttpResponse(e.optInt("status"), headers, body, saved))
                    }
                    true
                }
                else -> {
                    if (cont.isActive) {
                        cont.resumeWithException(NetworkException(e.optString("message").ifBlank { "网络请求失败" }))
                    }
                    true
                }
            }
        }
        cont.invokeOnCancellation {
            release()
            runCatching { module.post("cancel", jsonOf("id" to request.id)) }
        }
    }
}
