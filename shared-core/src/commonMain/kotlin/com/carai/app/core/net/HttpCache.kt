package com.carai.app.core.net

import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.cache.Cached
import com.carai.app.core.crypto.Digest
import com.carai.app.core.json.asInt
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.path
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.serialization.builtins.serializer

/**
 * 接口缓存的开关：GET 请求带上 [HttpCache.STORE] 这个请求头，成功的结果就存下来；不带就不存。
 * 请求永远走网络、返回网络结果；缓存只在主动调用 [HttpClient.cached] 时读取。
 * ```
 * http.get<ApiEnvelope<Home>>("/home", headers = HttpCache.STORE)   // 请求并存下来
 * http.cached<ApiEnvelope<Home>>("/home")                           // 读上次存的
 * ```
 */
object HttpCache {
    /** 值为 true 时缓存。只在 App 内部使用，不会发给服务端 */
    const val HEADER = "X-Cache-Store"
    val STORE: Map<String, String> = mapOf(HEADER to "true")
}

/**
 * 把带 [HttpCache.HEADER] 的 GET 结果写进 [store]（MMKV）。放在拦截器链最前面。
 *
 * 不存：非 2xx、业务码不为 0、`Cache-Control: no-store`、非文本内容、超过 [maxChars]。这时已有的旧缓存保留。
 *
 * @param store 按用户隔离的命名空间：登出时一起清除，切换账号互相看不到
 * @param varyBy 影响内容、但不在 URL 里的因素（语言）
 */
class HttpCacheInterceptor(
    private val store: CacheStore,
    private val varyBy: () -> String = { "" },
    private val maxChars: Int = 500_000,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        val name = req.headers.keys.firstOrNull { it.equals(HttpCache.HEADER, ignoreCase = true) } ?: return chain.proceed(req)
        val request = req.newBuilder().removeHeader(name).build()
        if (!req.headers[name].equals("true", ignoreCase = true)) return chain.proceed(request)
        require(req.method == HttpMethod.GET && !req.isDownload) { "只有普通 GET 请求能缓存" }
        lateinit var response: HttpResponse
        // 借用 CacheStore 的写入逻辑：请求途中切换了账号就不写
        store.fetch(key(req.url), String.serializer(), maxAgeMs = 0, CachePolicy.NETWORK_ONLY) {
            response = chain.proceed(request)
            if (storable(response)) AppResult.Success(response.bodyAsText()) else AppResult.Failure(AppError.Http(response.status, ""))
        }
        return response
    }

    /** 同步读，不发请求。不判断是否过期，存的时间见 [Cached.savedAtMillis] */
    fun read(url: String): Cached<String>? = store.getEntry(key(url), String.serializer())

    /** 删除 [url] 开头的缓存（不含查询参数，同一接口的各种参数一起删） */
    fun remove(url: String) = store.removePrefix(url.substringBefore('?'))

    /** 查询参数只存摘要：里面可能有坐标等个人信息 */
    private fun key(url: String) = url.substringBefore('?') + "?" + Digest.md5Hex(url.substringAfter('?', "") + "\n" + varyBy())

    private fun storable(res: HttpResponse): Boolean {
        if (!res.isSuccessful || res.body.size > maxChars || res.header("Cache-Control").orEmpty().contains("no-store", ignoreCase = true)) return false
        val type = res.header("Content-Type").orEmpty().lowercase()
        if (type.isNotEmpty() && "json" !in type && "text" !in type && "xml" !in type) return false
        // 业务失败也是 HTTP 200，存下来会让页面一直显示错误
        return (parseJsonOrNull(res.bodyAsText())?.path("code")?.asInt() ?: 0) == 0
    }
}
