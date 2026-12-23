package com.carai.app.core.cache

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile

/** 容量上限。[maxChars] 按 JSON 字符数算（中文约 3 字节，实际占用会大一些） */
data class CacheLimits(val maxEntries: Int = 300, val maxChars: Int = 4_000_000)

data class CacheStats(val entries: Int, val chars: Int)

/**
 * 带 LRU 索引的 KV 表。索引与数据存在同一个 KV 里，[KeyValueStore.clear] 会一起清掉。
 * 读取只更新内存里的使用时间，写入时才落盘：每次读都写一遍索引不值得，代价是进程被杀会丢掉最近的使用顺序。
 */
internal class CacheTable(
    private val kv: KeyValueStore,
    private val clock: AppClock,
    private val json: Json,
    private val limits: CacheLimits,
) {
    @Serializable
    private data class Meta(val size: Int, val used: Long)

    // 写时复制：Kuikly 线程与宿主主线程都会访问
    @Volatile
    private var loaded: Map<String, Meta>? = null

    private var index: Map<String, Meta>
        get() = loaded ?: load().also { loaded = it }
        set(value) { loaded = value }

    // 没有索引的旧数据（升级前写入的）使用时间记 0，最先淘汰
    private fun load(): Map<String, Meta> {
        val saved = kv.getObject<Map<String, Meta>>(INDEX, json).orEmpty()
        return (kv.keys() - INDEX).associateWith { saved[it] ?: Meta(kv.getString(it)?.length ?: 0, 0) }
    }

    fun keys(): Set<String> = index.keys

    fun get(key: String): String? {
        val raw = kv.getString(key) ?: return null
        index = index + (key to Meta(raw.length, clock.nowMillis()))
        return raw
    }

    fun put(key: String, raw: String) {
        if (raw.length > limits.maxChars) {
            remove(listOf(key))
            return
        }
        kv.putString(key, raw)
        val next = index + (key to Meta(raw.length, clock.nowMillis()))
        val evicted = overflow(next, keep = key)
        evicted.forEach { kv.remove(it) }
        save(next - evicted.toSet())
    }

    private fun overflow(all: Map<String, Meta>, keep: String): List<String> {
        var count = all.size
        var chars = all.values.sumOf { it.size.toLong() }
        if (count <= limits.maxEntries && chars <= limits.maxChars) return emptyList()
        return (all - keep).entries.sortedBy { it.value.used }.takeWhile { (_, meta) ->
            (count > limits.maxEntries || chars > limits.maxChars).also { over -> if (over) { count--; chars -= meta.size } }
        }.map { it.key }
    }

    fun remove(keys: List<String>) {
        if (keys.isEmpty()) return
        keys.forEach { kv.remove(it) }
        if (keys.any { it in index }) save(index - keys.toSet())
    }

    fun clear() {
        kv.clear()
        loaded = emptyMap()
    }

    fun stats() = CacheStats(index.size, index.values.sumOf { it.size })

    private fun save(next: Map<String, Meta>) {
        index = next
        kv.putObject(INDEX, next, json)
    }

    private companion object {
        const val INDEX = "__index"
    }
}
