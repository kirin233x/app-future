package com.carai.app.core.cache

import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppError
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
    /** 缓存未过期直接用缓存，否则请求网络；网络不可用时退回过期缓存（首页配置、Banner） */
    CACHE_FIRST,
    /** 先给缓存（哪怕过期）再请求网络，两次都回调（车况、首页列表：秒开 + 刷新） */
    CACHE_THEN_NETWORK,
    /** 先请求网络，网络不可用时用缓存（分页列表：在线要新的，离线有得看） */
    NETWORK_FIRST,
    /** 只走网络，成功后写缓存 */
    NETWORK_ONLY,
}

/**
 * 带来源的数据。
 * @param fromCache true 时 UI 可以显示「数据更新于 xx」
 * @param stale 可能已经过时：缓存超过有效期，或因断网而退回的缓存
 */
data class Cached<T>(val value: T, val fromCache: Boolean, val savedAtMillis: Long, val stale: Boolean = false)

/** [n] 是写入时的数据版本，与命名空间的 version 不一致就作废 */
@Serializable
private data class CacheEnvelope(val t: Long, val v: JsonElement, val n: Int = 1)

/**
 * 基于 KV 的对象缓存。业务缓存统一放 `KvIds.CACHE`，「清除缓存」一键清空；超出 [CacheLimits] 时淘汰最久没用的。
 *
 * 每个业务用自己的命名空间：
 * ```
 * private val cache = core.cache.namespace("community", version = 2, perUser = true)
 * cache.load("feed:recommend", serializer, maxAgeMs = 60_000) { api.feed() }.collect { r -> r.onSuccess { state = it.value } }
 * val page = cache.fetch("feed:recommend:0", serializer, maxAgeMs = 60_000) { api.feed() }   // 只要一个结果
 * ```
 * - version：模型不兼容时加 1，旧缓存自动作废
 * - perUser：按登录用户隔离，切换账号互相看不到；[clearUserData] 在登出时删除
 */
class CacheStore private constructor(
    private val table: CacheTable,
    private val clock: AppClock,
    private val json: Json,
    private val userId: () -> String?,
    private val name: String,
    private val version: Int,
    private val perUser: Boolean,
) {
    constructor(
        kv: KeyValueStore,
        clock: AppClock,
        json: Json = AppJson,
        limits: CacheLimits = CacheLimits(),
        userId: () -> String? = { null },
    ) : this(CacheTable(kv, clock, json, limits), clock, json, userId, name = "", version = 1, perUser = false)

    fun namespace(name: String, version: Int = 1, perUser: Boolean = false): CacheStore {
        require(name.isNotEmpty() && ':' !in name) { "命名空间不能为空或包含冒号" }
        return CacheStore(table, clock, json, userId, name, version, perUser)
    }

    /** 每次操作时求值：登录用户会变 */
    private val prefix: String
        get() = (if (perUser) "$USER_ROOT${userId() ?: GUEST}:" else "") + if (name.isEmpty()) "" else "$name:"

    fun <T> put(key: String, value: T, serializer: KSerializer<T>) = write(prefix + key, value, serializer)

    /**
     * 写入期间另一条线程可能退出或换了账号：[valid] 返回 false 时不写，写完才变成 false 的删掉刚写的，
     * 不会把旧账号的数据留在手机上，也不会写进新账号里
     */
    fun <T> putIf(key: String, value: T, serializer: KSerializer<T>, valid: () -> Boolean) {
        val target = prefix + key
        if (!valid() || target != prefix + key) return
        write(target, value, serializer)
        if (!valid() || target != prefix + key) table.remove(listOf(target))
    }

    private fun <T> write(fullKey: String, value: T, serializer: KSerializer<T>) {
        val env = CacheEnvelope(clock.nowMillis(), json.encodeToJsonElement(serializer, value), version)
        table.put(fullKey, json.encodeToString(CacheEnvelope.serializer(), env))
    }

    /** 读缓存（不论是否过期）；版本不符、解析失败视为没有缓存并删除 */
    fun <T> getEntry(key: String, serializer: KSerializer<T>): Cached<T>? {
        val full = prefix + key
        val raw = table.get(full) ?: return null
        val entry = runCatching {
            val env = json.decodeFromString(CacheEnvelope.serializer(), raw)
            if (env.n != version) null
            else Cached(json.decodeFromJsonElement(serializer, env.v), fromCache = true, savedAtMillis = env.t)
        }.getOrNull()
        if (entry == null) table.remove(listOf(full))
        return entry
    }

    /** 读未过期的缓存 */
    fun <T> get(key: String, serializer: KSerializer<T>, maxAgeMs: Long): T? =
        getEntry(key, serializer)?.takeIf { !isExpired(it, maxAgeMs) }?.value

    fun isExpired(entry: Cached<*>, maxAgeMs: Long): Boolean = clock.nowMillis() - entry.savedAtMillis > maxAgeMs

    fun remove(key: String) = table.remove(listOf(prefix + key))

    /** 删除指定前缀的缓存（如切换车辆后删 "status:"） */
    fun removePrefix(prefix: String) {
        val full = this.prefix + prefix
        table.remove(table.keys().filter { it.startsWith(full) })
    }

    /** 清空本命名空间；根缓存（`core.cache`）则清空全部 */
    fun clear() = if (prefix.isEmpty()) table.clear() else removePrefix("")

    /** 删除所有 perUser 命名空间的数据（登出时调用），公共缓存保留 */
    fun clearUserData() = table.remove(table.keys().filter { it.startsWith(USER_ROOT) })

    fun stats(): CacheStats = table.stats()

    /**
     * 按策略读取，可能先后发出缓存与网络两份数据。网络成功会写缓存；网络失败时：
     * - 有缓存可退（CACHE_FIRST / NETWORK_FIRST）→ 发出 `stale = true` 的缓存
     * - CACHE_THEN_NETWORK 已经发过缓存 → 再发一次 Failure，UI 保留数据、只提示错误
     * - 没有缓存 → 发 Failure
     */
    fun <T> load(
        key: String,
        serializer: KSerializer<T>,
        maxAgeMs: Long,
        policy: CachePolicy = CachePolicy.CACHE_THEN_NETWORK,
        fetch: suspend () -> AppResult<T>,
    ): Flow<AppResult<Cached<T>>> = flow {
        val cached = if (policy == CachePolicy.NETWORK_ONLY) null
        else getEntry(key, serializer)?.let { it.copy(stale = isExpired(it, maxAgeMs)) }
        if (cached != null) {
            if (policy == CachePolicy.CACHE_FIRST && !cached.stale) {
                emit(AppResult.Success(cached))
                return@flow
            }
            if (policy == CachePolicy.CACHE_THEN_NETWORK) emit(AppResult.Success(cached))
        }
        // 请求期间可能登出或切换账号：旧账号的结果直接丢弃，不写缓存
        val target = prefix + key
        when (val r = fetch()) {
            is AppResult.Success -> {
                if (target == prefix + key) {
                    write(target, r.value, serializer)
                    if (target != prefix + key) table.remove(listOf(target))
                }
                emit(AppResult.Success(Cached(r.value, fromCache = false, savedAtMillis = clock.nowMillis())))
            }
            is AppResult.Failure ->
                if (cached != null && policy != CachePolicy.CACHE_THEN_NETWORK && r.error.isUnreachable) emit(AppResult.Success(cached.copy(stale = true)))
                else emit(r)
        }
    }

    /** [load] 的单结果版本：在线返回网络数据，离线返回缓存。给 Paginator、UseCase 这类只要一个结果的调用方 */
    suspend fun <T> fetch(
        key: String,
        serializer: KSerializer<T>,
        maxAgeMs: Long,
        policy: CachePolicy = CachePolicy.NETWORK_FIRST,
        fetch: suspend () -> AppResult<T>,
    ): AppResult<Cached<T>> {
        require(policy != CachePolicy.CACHE_THEN_NETWORK) { "CACHE_THEN_NETWORK 有两个结果，请用 load" }
        var last: AppResult<Cached<T>>? = null
        load(key, serializer, maxAgeMs, policy, fetch).collect { last = it }
        return last!!
    }

    private companion object {
        const val USER_ROOT = "@"
        const val GUEST = "guest"
    }
}

/** 服务器够不着（断网、超时、5xx）：值得退回缓存或稍后重试；4xx、业务错误是服务器明确的答复，不算 */
val AppError.isUnreachable: Boolean
    get() = this is AppError.Network || (this is AppError.Http && (status >= 500 || status == 408 || status == 429))
