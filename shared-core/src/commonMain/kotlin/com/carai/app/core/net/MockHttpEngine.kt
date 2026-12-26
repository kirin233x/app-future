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
 * 路由按注册顺序匹配；未匹配返回 404。
 */
class MockHttpEngine(private val latencyMs: Long = 0) : HttpEngine {
    private class Route(val method: HttpMethod?, val matches: (url: String) -> Boolean, val handler: suspend (HttpRequest) -> HttpResponse)

    private val routes = mutableListOf<Route>()

    /** 记录所有收到的请求，便于断言 */
    val requests = mutableListOf<HttpRequest>()

    fun on(method: HttpMethod?, pathFragment: String, handler: suspend (HttpRequest) -> HttpResponse) = apply {
        routes += Route(method, { it.contains(pathFragment) }, handler)
    }

    /**
     * 按路径模板匹配（推荐）：`route(GET, "/posts/{id}") { it.path("id") }`。
     * 模板与 URL 路径的**末尾若干段**逐段比较，`{x}` 匹配任意一段，所以 baseUrl 里可以带前缀。
     * 先登记的优先：`/posts` 也会匹配 `/search/posts`，更长的模板要先登记。
     */
    fun route(method: HttpMethod, template: String, handler: suspend (MockRequest) -> HttpResponse) = apply {
        val t = template.trim('/').split('/')
        fun match(url: String): Map<String, String>? {
            val segments = url.substringBefore('?').substringAfter("://").split('/').drop(1).filter { it.isNotEmpty() }
            if (segments.size < t.size) return null
            val params = HashMap<String, String>()
            t.zip(segments.takeLast(t.size)).forEach { (expect, actual) ->
                if (expect.startsWith("{")) params[expect.trim('{', '}')] = Url.decode(actual) else if (expect != actual) return null
            }
            return params
        }
        routes += Route(method, { match(it) != null }) { handler(MockRequest(it, match(it.url).orEmpty())) }
    }

    override suspend fun execute(request: HttpRequest): HttpResponse {
        requests += request
        if (latencyMs > 0) delay(latencyMs)
        val route = routes.firstOrNull { (it.method == null || it.method == request.method) && it.matches(request.url) }
            ?: return text(404, "no mock route for $request")
        val response = route.handler(request)
        // 模拟上传 / 下载进度
        request.onProgress?.let { cb ->
            val total = if (request.isDownload) response.body.size.toLong() else 100L
            cb(TransferProgress(total / 2, total))
            cb(TransferProgress(total, total))
        }
        val sink = request.sink
        if (sink?.onChunk != null && response.isSuccessful) {
            sink.onHeaders(response.headers)
            // 故意切得很碎，汉字也会被切开
            response.body.toList().chunked(7).forEach { sink.onChunk.invoke(it.toByteArray()) }
            return HttpResponse(response.status, response.headers, ByteArray(0))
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

/** [MockHttpEngine.route] 的请求：路径参数、查询参数、Header、JSON body */
class MockRequest(val raw: HttpRequest, private val pathParams: Map<String, String>) {
    private val queryParams: Map<String, String> =
        raw.url.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { Url.decode(it.substringBefore('=')) to Url.decode(it.substringAfter('=')) }

    fun path(name: String): String = pathParams.getValue(name)
    fun query(name: String): String? = queryParams[name]
    fun header(name: String): String? = raw.headers[name]
    val bodyText: String get() = raw.body?.decodeToString().orEmpty()
}
