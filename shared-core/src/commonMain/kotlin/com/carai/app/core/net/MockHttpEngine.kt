package com.carai.app.core.net

import kotlinx.coroutines.delay

/**
 * 内存 Mock 引擎：单测、离线演示、后端未就绪时使用。
 * ```
 * val engine = MockHttpEngine().apply {
 *     on(HttpMethod.GET, "/user") { MockHttpEngine.json(200, """{"id":1}""") }
 *     on(HttpMethod.POST, "/auth/login") { req -> MockHttpEngine.json(200, """{"token":"t"}""") }
 * }
 * ```
 * 路由按注册顺序匹配：url 包含 pathFragment 且方法相同。未匹配返回 404。
 */
class MockHttpEngine(private val latencyMs: Long = 0) : HttpEngine {
    private class Route(val method: HttpMethod?, val pathFragment: String, val handler: suspend (HttpRequest) -> HttpResponse)

    private val routes = mutableListOf<Route>()

    /** 记录所有收到的请求，便于断言 */
    val requests = mutableListOf<HttpRequest>()

    fun on(method: HttpMethod?, pathFragment: String, handler: suspend (HttpRequest) -> HttpResponse) = apply {
        routes += Route(method, pathFragment, handler)
    }

    override suspend fun execute(request: HttpRequest): HttpResponse {
        requests += request
        if (latencyMs > 0) delay(latencyMs)
        val route = routes.firstOrNull { (it.method == null || it.method == request.method) && request.url.contains(it.pathFragment) }
            ?: return text(404, "no mock route for $request")
        val response = route.handler(request)
        // 模拟上传 / 下载进度
        request.onProgress?.let { cb ->
            val total = if (request.isDownload) response.body.size.toLong() else 100L
            cb(TransferProgress(total / 2, total))
            cb(TransferProgress(total, total))
        }
        if (request.isDownload) {
            return HttpResponse(response.status, response.headers, ByteArray(0), savedPath = request.downloadTo)
        }
        return response
    }

    companion object {
        fun json(status: Int, body: String) =
            HttpResponse(status, mapOf("Content-Type" to "application/json"), body.encodeToByteArray())

        fun text(status: Int, body: String) =
            HttpResponse(status, mapOf("Content-Type" to "text/plain"), body.encodeToByteArray())

        /** 模拟断网 */
        fun networkError(message: String = "mock network error"): Nothing = throw NetworkException(message)
    }
}
