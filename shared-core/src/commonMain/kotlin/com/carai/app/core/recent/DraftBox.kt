package com.carai.app.core.recent

import com.carai.app.core.json.AppJson
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 草稿箱：发帖、评论、长表单写到一半退出（或进程被杀）后可以接着写。按登录用户隔离，超过 [maxAgeMs] 自动作废。
 * ```
 * core.drafts.save("post", draft, PostDraft.serializer())     // 输入时配合防抖保存
 * core.drafts.load("post", PostDraft.serializer())            // 打开页面时恢复
 * core.drafts.remove("post")                                  // 提交成功后
 * ```
 */
class DraftBox(
    private val kv: KeyValueStore,
    private val clock: AppClock,
    private val maxAgeMs: Long = 30L * 24 * 3600_000,
    private val userId: () -> String?,
) {
    @Serializable
    private data class Entry(val savedAt: Long, val value: JsonElement)

    private fun id(key: String) = "draft.${userId() ?: "guest"}.$key"

    fun <T> save(key: String, value: T, serializer: KSerializer<T>) =
        kv.putObject(id(key), Entry(clock.nowMillis(), AppJson.encodeToJsonElement(serializer, value)))

    /** 没有、过期、或版本升级后字段对不上时返回 null */
    fun <T> load(key: String, serializer: KSerializer<T>): T? {
        val entry = kv.getObject<Entry>(id(key)) ?: return null
        if (clock.nowMillis() - entry.savedAt > maxAgeMs) { remove(key); return null }
        return runCatching { AppJson.decodeFromJsonElement(serializer, entry.value) }.getOrNull()
    }

    fun remove(key: String) = kv.remove(id(key))
}
