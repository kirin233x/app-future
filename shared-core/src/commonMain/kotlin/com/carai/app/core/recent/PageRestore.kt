package com.carai.app.core.recent

import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.serialization.Serializable

/**
 * App 在后台被系统回收后，再打开时回到原来的地方（`core.restore`）：选中的 Tab、筛选、列表位置。
 *
 * 切到后台时才存，只在离开 [MAX_AWAY_MS] 以内、同一个账号下有效，读一次就作废：恢复出来的页面如果有问题，下次不会再进去。
 * 只放「在看哪里」，不放表单、令牌、待确认的操作；表单用 `core.drafts`。
 */
class PageRestore(private val accounts: AccountStores, private val clock: AppClock) {
    @Serializable
    private data class Saved(val atMs: Long, val values: Map<String, String>)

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
        val kv = accounts.of(owner)
        if (current.isEmpty()) kv.remove(KEY) else kv.putObject(KEY, Saved(clock.nowMillis(), current))
    }

    /** 页面在同一个进程里被系统重建：用内存里的值再恢复一次 */
    fun recreate() { if (current.isNotEmpty()) restored = current }

    private fun readSaved(): Map<String, String> {
        val kv = accounts.of(owner)
        val saved = kv.getObject<Saved>(KEY) ?: return emptyMap()
        kv.remove(KEY)
        return saved.values.takeIf { clock.nowMillis() - saved.atMs in 0..MAX_AWAY_MS }.orEmpty()
    }

    /** 换了账号，之前的都不算数 */
    private fun checkOwner() {
        val user = accounts.userId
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
