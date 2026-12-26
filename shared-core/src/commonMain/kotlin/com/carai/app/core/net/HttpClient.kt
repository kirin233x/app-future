package com.carai.app.core.net

import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.cache.Cached
import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.getOrNull
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import kotlin.coroutines.cancellation.CancellationException

data class HttpConfig(
    /** 接口根地址，如 https://api.example.com/v1 */
    val baseUrl: String = "",
    /** 动态根地址（环境切换用，优先于 [baseUrl]），每次请求时求值 */
    val baseUrlProvider: (() -> String)? = null,
    val defaultHeaders: Map<String, String> = emptyMap(),
    val timeoutSeconds: Int = HttpRequest.DEFAULT_TIMEOUT_SECONDS,
) {
    fun resolveBaseUrl(): String = baseUrlProvider?.invoke() ?: baseUrl
}

/**
 * 业务层使用的 HTTP 客户端：拼 URL、JSON 编解码、拦截器链、错误归一化为 [AppResult]。
 *
 * ```
 * val user: AppResult<User> = http.get("/user/profile", query = mapOf("id" to 1))
 * val resp: AppResult<LoginResp> = http.post("/auth/login", jsonBody(LoginReq(phone, code)))
 * ```
 * 返回形式：对象 [get] / [request]、JSON 树 [requestJson]、文本 [requestText]、原始响应 [requestRaw]。
 * 上传 / 下载：[upload] / [download]，同样经过拦截器链（鉴权头、日志对它们同样生效）。
 * 所有方法都是 suspend；在 Kuikly 页面里从 Compose 的协程作用域（LaunchedEffect / rememberCoroutineScope）调用，
 * 回调会回到 Kuikly 线程，可以直接更新 State。
 */
class HttpClient(
    private val engine: HttpEngine,
    val config: HttpConfig = HttpConfig(),
    private val interceptors: List<Interceptor> = emptyList(),
    val json: Json = AppJson,
    /** 最里层的拦截器，在 [interceptors] 之后：看到的就是真正发出去的请求（日志） */
    private val networkInterceptors: List<Interceptor> = emptyList(),
) {
    /** 生成共享同一引擎的新客户端（换 baseUrl / 追加拦截器） */
    fun newClient(
        config: HttpConfig = this.config,
        extraInterceptors: List<Interceptor> = emptyList(),
    ): HttpClient = HttpClient(engine, config, interceptors + extraInterceptors, json, networkInterceptors)

    private val httpCache: HttpCacheInterceptor? = interceptors.filterIsInstance<HttpCacheInterceptor>().firstOrNull()

    /** 最底层：经过拦截器链发送原始请求。传输失败抛 NetworkException。 */
    suspend fun execute(request: HttpRequest): HttpResponse =
        RealChain(interceptors + networkInterceptors, 0, request, engine).proceed(request)

    /** 发送请求并把结果归一化为 AppResult<HttpResponse>（不解析 body） */
    suspend fun send(
        method: HttpMethod,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
        multipart: List<MultipartPart>? = null,
        downloadTo: String? = null,
        timeoutSeconds: Int = config.timeoutSeconds,
        onProgress: ((TransferProgress) -> Unit)? = null,
        cache: HttpCache? = null,
    ): AppResult<HttpResponse> {
        require(cache == null || httpCache != null) { "这个客户端没有配置 HttpCacheInterceptor" }
        val allHeaders = LinkedHashMap(config.defaultHeaders)
        if (contentType != null) allHeaders["Content-Type"] = contentType
        allHeaders.putAll(headers)
        // 下载不压缩：压缩后服务端不给总长度，进度条没法显示；安装包、图片、视频本来也压不动
        if (allHeaders.keys.none { it.equals(ACCEPT_ENCODING, ignoreCase = true) }) allHeaders[ACCEPT_ENCODING] = if (downloadTo == null) "gzip" else "identity"
        val request = HttpRequest(
            method = method,
            url = Url.build(config.resolveBaseUrl(), path, query),
            headers = allHeaders,
            body = body,
            timeoutSeconds = timeoutSeconds,
            multipart = multipart,
            downloadTo = downloadTo,
            onProgress = onProgress,
            cache = cache,
        )
        return try {
            val response = execute(request)
            when {
                response.status == 401 -> AppResult.Failure(AppError.Unauthorized())
                !response.isSuccessful -> AppResult.Failure(AppError.Http(response.status, response.bodyAsText().take(2000)))
                else -> AppResult.Success(response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NetworkException) {
            AppResult.Failure(AppError.Network(e.message ?: "network error", e))
        } catch (e: Throwable) {
            AppResult.Failure(AppError.Unknown(e.message ?: "request failed", e))
        }
    }

    /** 原始响应：状态码、响应头、字节。其他返回形式都由它转换而来 */
    suspend fun requestRaw(
        method: HttpMethod,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        cache: HttpCache? = null,
    ): AppResult<HttpResponse> {
        val bytes = body?.let { json.encodeToString(JsonElement.serializer(), it).encodeToByteArray() }
        return send(method, path, query, headers, bytes, if (bytes != null) JSON_CONTENT_TYPE else null, cache = cache)
    }

    /** 按 [deserializer] 解析成对象 */
    suspend fun <T> request(
        method: HttpMethod,
        path: String,
        deserializer: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        cache: HttpCache? = null,
    ): AppResult<T> = requestRaw(method, path, query, headers, body, cache).flatMap { decode(it, deserializer) }

    /** 文本，不解析 */
    suspend fun requestText(
        method: HttpMethod,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        cache: HttpCache? = null,
    ): AppResult<String> = requestRaw(method, path, query, headers, body, cache).map { it.bodyAsText() }

    /** JSON 树，结构不固定时用；取值见 JsonExt（`json.path("a.b[0]").asString()`） */
    suspend fun requestJson(
        method: HttpMethod,
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        cache: HttpCache? = null,
    ): AppResult<JsonElement> = request(method, path, JsonElement.serializer(), query, headers, body, cache)

    // ---- 用缓存渲染页面 ----

    /**
     * 按策略取数据，页面收到一次就刷新一次。默认先给缓存（有的话）再给网络结果；网络失败时再发一次 Failure，页面保留数据只提示。
     * ```
     * http.load<ApiEnvelope<Home>>("/home").unwrapData().collect { r -> r.onSuccess { home = it.value }.onFailure { toast(it.userMessage) } }
     * ```
     */
    fun <T> load(
        path: String,
        deserializer: DeserializationStrategy<T>,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        cache: HttpCache = HttpCache(CachePolicy.CACHE_THEN_NETWORK),
    ): Flow<AppResult<Cached<T>>> = flow {
        suspend fun once(policy: CachePolicy) = requestRaw(HttpMethod.GET, path, query, headers, cache = cache.copy(policy = policy)).flatMap { toCached(it, deserializer) }
        if (cache.policy == CachePolicy.CACHE_THEN_NETWORK) {
            once(CachePolicy.CACHE_ONLY).onSuccess { emit(AppResult.Success(it)) }
            emit(once(CachePolicy.NETWORK_ONLY))
        } else {
            emit(once(cache.policy))
        }
    }

    inline fun <reified T> load(
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        cache: HttpCache = HttpCache(CachePolicy.CACHE_THEN_NETWORK),
    ): Flow<AppResult<Cached<T>>> = load(path, serializer<T>(), query, headers, cache)

    /** 直接读缓存，不发请求、不挂起：第一帧就能渲染上次的内容。没有缓存或格式已变返回 null */
    fun <T> cached(path: String, deserializer: DeserializationStrategy<T>, query: Map<String, Any?> = emptyMap(), maxAgeMs: Long = HttpCache(CachePolicy.CACHE_ONLY).maxAgeMs): Cached<T>? =
        httpCache?.peek(Url.build(config.resolveBaseUrl(), path, query), maxAgeMs)?.let { toCached(it, deserializer).getOrNull() }

    inline fun <reified T> cached(path: String, query: Map<String, Any?> = emptyMap()): Cached<T>? = cached(path, serializer<T>(), query)

    /** 删除 [path] 开头的接口缓存，提交修改后调用 */
    fun removeCached(path: String) {
        httpCache?.remove(Url.build(config.resolveBaseUrl(), path))
    }

    private fun <T> toCached(res: HttpResponse, deserializer: DeserializationStrategy<T>): AppResult<Cached<T>> =
        decode(res, deserializer).map { Cached(it, fromCache = res.cache != null, savedAtMillis = res.cache?.savedAtMillis ?: httpCache?.nowMillis() ?: 0, stale = res.cache?.stale ?: false) }

    /**
     * 上传文件（multipart/form-data）。
     * ```
     * http.upload("/file/upload", listOf(MultipartPart.file("file", path), MultipartPart.field("type", "avatar"))) { p ->
     *     progress = p.fraction
     * }
     * ```
     * 返回原始响应；需要解析 JSON 时再 `http.decode(resp, Serializer)` 或用 [uploadFor]。
     */
    suspend fun upload(
        path: String,
        parts: List<MultipartPart>,
        headers: Map<String, String> = emptyMap(),
        timeoutSeconds: Int = maxOf(config.timeoutSeconds, 120),
        onProgress: ((TransferProgress) -> Unit)? = null,
    ): AppResult<HttpResponse> = send(
        HttpMethod.POST, path, headers = headers, multipart = parts,
        timeoutSeconds = timeoutSeconds, onProgress = onProgress,
    )

    suspend inline fun <reified T> uploadFor(
        path: String,
        parts: List<MultipartPart>,
        headers: Map<String, String> = emptyMap(),
        noinline onProgress: ((TransferProgress) -> Unit)? = null,
    ): AppResult<T> = when (val r = upload(path, parts, headers, onProgress = onProgress)) {
        is AppResult.Failure -> r
        is AppResult.Success -> decode(r.value, serializer<T>())
    }

    /**
     * 下载文件到 [savePath]（父目录自动创建，已存在会覆盖），成功返回文件路径。
     * [url] 可以是完整 URL（CDN）或相对 baseUrl 的路径。
     */
    suspend fun download(
        url: String,
        savePath: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSeconds: Int = maxOf(config.timeoutSeconds, 300),
        onProgress: ((TransferProgress) -> Unit)? = null,
    ): AppResult<String> = when (val r = send(
        HttpMethod.GET, url, headers = headers, downloadTo = savePath,
        timeoutSeconds = timeoutSeconds, onProgress = onProgress,
    )) {
        is AppResult.Failure -> r
        is AppResult.Success -> AppResult.Success(r.value.savedPath ?: savePath)
    }

    fun <T> decode(response: HttpResponse, deserializer: DeserializationStrategy<T>): AppResult<T> =
        try {
            AppResult.Success(json.decodeFromString(deserializer, response.bodyAsText()))
        } catch (e: Throwable) {
            AppResult.Failure(AppError.Parse("响应解析失败：${e.message}", e))
        }

    suspend inline fun <reified T> get(
        path: String,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        cache: HttpCache? = null,
    ): AppResult<T> = request(HttpMethod.GET, path, serializer<T>(), query, headers, cache = cache)

    suspend inline fun <reified T> post(
        path: String,
        body: JsonElement? = null,
        query: Map<String, Any?> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): AppResult<T> = request(HttpMethod.POST, path, serializer<T>(), query, headers, body)

    suspend inline fun <reified T> put(path: String, body: JsonElement? = null, headers: Map<String, String> = emptyMap()): AppResult<T> =
        request(HttpMethod.PUT, path, serializer<T>(), headers = headers, body = body)

    suspend inline fun <reified T> delete(path: String, query: Map<String, Any?> = emptyMap(), headers: Map<String, String> = emptyMap()): AppResult<T> =
        request(HttpMethod.DELETE, path, serializer<T>(), query, headers)

    companion object {
        private const val ACCEPT_ENCODING = "Accept-Encoding"
        const val JSON_CONTENT_TYPE = "application/json; charset=utf-8"
    }
}
