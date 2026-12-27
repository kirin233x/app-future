package com.carai.app.core.recent

import com.carai.app.core.json.AppJson
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * App 在后台被系统回收后，再打开时回到原来的地方（`core.restore`）：选中的 Tab、筛选、列表位置。
 *
 * 切到后台时才存，只在离开 [MAX_AWAY_MS] 以内、同一个账号下有效，读一次就作废：恢复出来的页面如果有问题，下次不会再进去。
 * 只放「在看哪里」，不放表单、令牌、待确认的操作；表单用 `core.drafts`。
 */
class PageRestore(private val kv: KeyValueStore, private val clock: AppClock, private val userId: () -> String?) {
    @Serializable
    private data class Saved(val user: String?, val atMs: Long, val values: Map<String, String>)

    private var owner: String? = null
    private var current = mapOf<String, String>()
    private var restored: Map<String, String>? = null

    /** 上次离开时存的值，每个 [key] 只给一次；没有就是 null */
    fun take(key: String): String? {
        checkOwner()
        val values = restored ?: readSaved().also { restored = it }
        restored = values - key
        return values[key]
    }

    /** 记下现在的值，null 是删掉。滑动停下、切换筛选时调用，只写内存 */
    fun put(key: String, value: String?) {
        checkOwner()
        current = if (value == null) current - key else current + (key to value)
    }

    /** 切到后台时存盘 */
    fun save() {
        checkOwner()
        if (current.isEmpty()) kv.remove(KEY) else kv.putObject(KEY, Saved(owner, clock.nowMillis(), current))
    }

    /** 页面在同一个进程里被系统重建：用内存里的值再恢复一次 */
    fun recreate() { if (current.isNotEmpty()) restored = current }

    private fun readSaved(): Map<String, String> {
        val saved = kv.getObject<Saved>(KEY) ?: return emptyMap()
        kv.remove(KEY)
        return saved.values.takeIf { saved.user == owner && clock.nowMillis() - saved.atMs in 0..MAX_AWAY_MS }.orEmpty()
    }

    /** 换了账号，之前的都不算数 */
    private fun checkOwner() {
        val user = userId()
        if (user == owner) return
        // 第一次调用时还没读过盘，不算换账号
        if (owner != null || restored != null || current.isNotEmpty()) { current = emptyMap(); restored = emptyMap() }
        owner = user
    }

    companion object {
        const val MAX_AWAY_MS = 30L * 60_000
        private const val KEY = "page_restore"
    }
}

/**
 * 列表看到哪一项。[id] 是最上面那一项，[offset] 是它被滑出去的像素；
 * [before]（由近到远）、[after] 是它前后的几项，它被删掉时用来找最近的。
 */
@Serializable
data class ListAnchor(val id: String, val offset: Int = 0, val before: List<String> = emptyList(), val after: List<String> = emptyList()) {
    /** 在现在的列表里对应第几项、滑出多少；一项都没有了返回 null */
    fun locate(ids: List<String>): Pair<Int, Int>? {
        val index = ids.withIndex().associate { it.value to it.index }
        index[id]?.let { return it to offset }
        for (d in 0 until maxOf(before.size, after.size)) {
            after.getOrNull(d)?.let(index::get)?.let { return it to 0 }
            before.getOrNull(d)?.let(index::get)?.let { return it to 0 }
        }
        return null
    }

    /** 列表已经加载过了这个位置，再往下加载也不会找到 [id] */
    fun passed(ids: List<String>): Boolean = ids.toSet().let { s -> id in s || after.any { it in s } }

    fun encode(): String = AppJson.encodeToString(this)

    companion object {
        private const val AROUND = 10

        fun of(ids: List<String>, index: Int, offset: Int): ListAnchor? {
            val id = ids.getOrNull(index) ?: return null
            return ListAnchor(id, offset, ids.subList(maxOf(0, index - AROUND), index).asReversed().toList(), ids.drop(index + 1).take(AROUND))
        }

        fun decode(raw: String): ListAnchor? = runCatching { AppJson.decodeFromString<ListAnchor>(raw) }.getOrNull()
    }
}
