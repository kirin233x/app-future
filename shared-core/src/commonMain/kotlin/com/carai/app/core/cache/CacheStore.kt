package com.carai.app.core.cache

import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** 缓存读取策略 */
enum class CachePolicy {
    /** 缓存未过期直接用缓存，否则请求网络（首页配置、Banner） */
    CACHE_FIRST,
    /** 先给缓存（哪怕过期）再请求网络，两次都回调（车况、首页列表：秒开 + 刷新） */
    CACHE_THEN_NETWORK,
    /** 只走网络，成功后写缓存 */
    NETWORK_ONLY,
}

/** 带来源的数据：[fromCache] 为 true 时 UI 可以显示「数据更新于 xx」 */
data class Cached<T>(val value: T, val fromCache: Boolean, val savedAtMillis: Long)

@Serializable
private data class CacheEnvelope(val t: Long, val v: JsonElement)

/**
 * 基于 KV 的对象缓存（带时间戳与过期判断）。业务缓存统一放 `KvIds.CACHE`，「清除缓存」一键清空。
 *
 * ```
 * cache.load("car:status:$vin", VehicleStatus.serializer(), maxAgeMs = 60_000, CachePolicy.CACHE_THEN_NETWORK) {
 *     repo.status(vin)
 * }.collect { r -> r.onSuccess { state = it.value } }
 * ```
 */
class CacheStore(private val kv: KeyValueStore, private val clock: AppClock, private val json: Json = AppJson) {

    fun <T> put(key: String, value: T, serializer: KSerializer<T>) {
        val env = CacheEnvelope(clock.nowMillis(), json.encodeToJsonElement(serializer, value))
        kv.putString(key, json.encodeToString(CacheEnvelope.serializer(), env))
    }

    /** 读缓存（不论是否过期）；解析失败视为没有缓存 */
    fun <T> getEntry(key: String, serializer: KSerializer<T>): Cached<T>? {
        val raw = kv.getString(key) ?: return null
        return runCatching {
            val env = json.decodeFromString(CacheEnvelope.serializer(), raw)
            Cached(json.decodeFromJsonElement(serializer, env.v), fromCache = true, savedAtMillis = env.t)
        }.getOrNull()
    }

    /** 读未过期的缓存 */
    fun <T> get(key: String, serializer: KSerializer<T>, maxAgeMs: Long): T? =
        getEntry(key, serializer)?.takeIf { !isExpired(it, maxAgeMs) }?.value

    fun isExpired(entry: Cached<*>, maxAgeMs: Long): Boolean = clock.nowMillis() - entry.savedAtMillis > maxAgeMs

    fun remove(key: String) = kv.remove(key)

    /** 删除指定前缀的缓存（如切换车辆后删 "car:"） */
    fun removePrefix(prefix: String) = kv.keys().filter { it.startsWith(prefix) }.forEach { kv.remove(it) }

    fun clear() = kv.clear()

    /**
     * 按策略读取。网络成功会写缓存；网络失败时：
     * - 之前已经发出过缓存 → 再发一次 Failure，UI 可保留缓存数据只提示错误
     * - 没有缓存 → 发 Failure
     */
    fun <T> load(
        key: String,
        serializer: KSerializer<T>,
        maxAgeMs: Long,
        policy: CachePolicy = CachePolicy.CACHE_THEN_NETWORK,
        fetch: suspend () -> AppResult<T>,
    ): Flow<AppResult<Cached<T>>> = flow {
        val cached = if (policy == CachePolicy.NETWORK_ONLY) null else getEntry(key, serializer)
        if (cached != null) {
            if (policy == CachePolicy.CACHE_FIRST && !isExpired(cached, maxAgeMs)) {
                emit(AppResult.Success(cached))
                return@flow
            }
            if (policy == CachePolicy.CACHE_THEN_NETWORK) emit(AppResult.Success(cached))
        }
        when (val r = fetch()) {
            is AppResult.Success -> {
                put(key, r.value, serializer)
                emit(AppResult.Success(Cached(r.value, fromCache = false, savedAtMillis = clock.nowMillis())))
            }
            is AppResult.Failure -> emit(r)
        }
    }
}
