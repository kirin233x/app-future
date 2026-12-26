package com.carai.app.core.net

import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.cache.Cached
import com.carai.app.core.crypto.Digest
import com.carai.app.core.json.asInt
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.path
import com.carai.app.core.log.Log
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** 这次 GET 请求怎么用缓存。[maxAgeMs] 内算新鲜 */
data class HttpCache(val policy: CachePolicy, val maxAgeMs: Long = 5 * 60_000L)

/** 响应来自缓存时的信息；[stale] 可能已经过时 */
class CacheHit(val savedAtMillis: Long, val stale: Boolean)

/**
 * 响应缓存：带了 [HttpRequest.cache] 的 GET 请求，按策略读写 [store]（MMKV）。放在拦截器链最前面，命中时不会触发换令牌、重试。
 *
 * 不缓存：非 2xx、业务码不为 0、`Cache-Control: no-store`、非文本内容、超过 [maxChars]。
 *
 * @param store 按用户隔离的命名空间：登出时一起清除，切换账号互相看不到
 * @param varyBy 影响内容、但不在 URL 里的因素（语言）
 */
class HttpCacheInterceptor(
    private val store: CacheStore,
    private val varyBy: () -> String = { "" },
    private val maxChars: Int = 500_000,
) : Interceptor {
    @Serializable
    private data class Entry(val status: Int, val type: String, val body: String)

    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        val cache = req.cache ?: return chain.proceed(req)
        require(req.method == HttpMethod.GET && !req.isDownload) { "只有普通 GET 请求能缓存" }
        require(cache.policy != CachePolicy.CACHE_THEN_NETWORK) { "CACHE_THEN_NETWORK 有两个结果，请用 HttpClient.load" }
        var response: HttpResponse? = null
        var failure: NetworkException? = null
        val result = store.fetch(key(req.url), Entry.serializer(), cache.maxAgeMs, cache.policy) {
            try {
                val res = chain.proceed(req).also { response = it }
                when {
                    !res.isSuccessful -> AppResult.Failure(AppError.Http(res.status, ""))
                    !storable(res) -> AppResult.Failure(AppError.Parse("not cacheable"))
                    else -> AppResult.Success(Entry(res.status, res.header("Content-Type").orEmpty(), res.bodyAsText()))
                }
            } catch (e: NetworkException) {
                failure = e
                AppResult.Failure(AppError.Network(e.message.orEmpty(), e))
            }
        }
        result.getOrNull()?.takeIf { it.fromCache }?.let {
            Log.d(LoggingInterceptor.TAG, "<-- [${req.id}] CACHE ${req.method} ${req.url.substringBefore('?')}${if (it.stale) " (stale)" else ""}")
            return it.toResponse()
        }
        return response ?: throw failure ?: NetworkException("没有缓存")
    }

    internal fun nowMillis(): Long = store.nowMillis()

    /** 同步读缓存，不发请求 */
    fun peek(url: String, maxAgeMs: Long): HttpResponse? {
        val entry = store.getEntry(key(url), Entry.serializer()) ?: return null
        return entry.copy(stale = store.isExpired(entry, maxAgeMs)).toResponse()
    }

    /** 删除 [url] 开头的缓存（不含查询参数，同一接口的各种参数一起删） */
    fun remove(url: String) = store.removePrefix(url.substringBefore('?'))

    private fun Cached<Entry>.toResponse() =
        HttpResponse(value.status, mapOf("Content-Type" to value.type), value.body.encodeToByteArray(), cache = CacheHit(savedAtMillis, stale))

    /** 查询参数只存摘要：里面可能有坐标等个人信息 */
    private fun key(url: String) = url.substringBefore('?') + "?" + Digest.md5Hex(url.substringAfter('?', "") + "\n" + varyBy())

    private fun storable(res: HttpResponse): Boolean {
        if (res.header("Cache-Control").orEmpty().contains("no-store", ignoreCase = true) || res.body.size > maxChars) return false
        val type = res.header("Content-Type").orEmpty().lowercase()
        if (type.isNotEmpty() && "json" !in type && "text" !in type && "xml" !in type) return false
        // 业务失败也是 HTTP 200，存下来会让页面一直显示错误
        return (parseJsonOrNull(res.bodyAsText())?.path("code")?.asInt() ?: 0) == 0
    }
}

/** [HttpClient.load] 配合 [ApiEnvelope] 用：取出 data，业务错误转成 Failure */
fun <T> Flow<AppResult<Cached<ApiEnvelope<T>>>>.unwrapData(): Flow<AppResult<Cached<T>>> = map { it.unwrapData() }

fun <T> AppResult<Cached<ApiEnvelope<T>>>.unwrapData(): AppResult<Cached<T>> = when (this) {
    is AppResult.Failure -> this
    is AppResult.Success -> when (val data = AppResult.Success(value.value).unwrap()) {
        is AppResult.Failure -> data
        is AppResult.Success -> AppResult.Success(Cached(data.value, value.fromCache, value.savedAtMillis, value.stale))
    }
}
