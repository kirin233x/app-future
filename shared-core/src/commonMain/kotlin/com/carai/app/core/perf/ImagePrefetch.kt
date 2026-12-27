package com.carai.app.core.perf

import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 提前下载马上要滑到的图片（`core.imagePrefetch`）。这里只决定「什么时候下哪几张」，下载由 uikit 的 `PrefetchImages` 执行。
 * 所有列表共用一份预算：同时最多 [PARALLEL] 张，一分钟最多 [PER_MINUTE] 张（移动网络减半）。
 *
 * 屏幕上还有图片没出来、断网、内存紧张时不开始新的；下载失败或很慢说明网络不好，停 [HOLD_MS] 再说。
 * 只在 Kuikly 线程调用。
 */
class ImagePrefetch(
    private val network: NetworkMonitor,
    private val memory: StateFlow<MemoryLevel>,
    private val clock: AppClock,
    private val report: (loaded: Int, used: Int, failed: Int) -> Unit = { _, _, _ -> },
) {
    /** 一次下载，[owner] 是哪个列表要的 */
    data class Item(val owner: Any, val url: String)

    private val _running = MutableStateFlow<List<Item>>(emptyList())
    /** 正在下载的，按 [Item.owner] 取自己的那几张 */
    val running: StateFlow<List<Item>> = _running.asStateFlow()

    private var pending = emptyList<Item>()
    /** 屏幕上正在加载的图片数 */
    private var visible = 0
    private var holdUntil = 0L
    private var starts = emptyList<Long>()
    private val startedAt = HashMap<String, Long>()
    /** 已经在缓存里的，重复滑过不再下载；值表示是预取来的、还没有显示过 */
    private val known = LinkedHashMap<String, Boolean>()
    private var loaded = 0
    private var used = 0
    private var failed = 0

    /** 这个列表接下来要用的图片，按先后排好；会替换掉上一次要的，已经不要的不再下载。空列表就是取消 */
    fun want(owner: Any, urls: List<String>) {
        val wanted = urls.filter { it.startsWith("http") && it !in known }.distinct()
        _running.value = _running.value.filter { it.owner != owner || it.url in wanted }
        pending = pending.filter { it.owner != owner } + wanted.map { Item(owner, it) }
        pump()
    }

    fun done(item: Item, ok: Boolean) {
        if (item !in _running.value) return
        _running.value = _running.value - item
        val cost = clock.nowMillis() - (startedAt.remove(item.url) ?: 0)
        if (ok) { loaded++; if (item.url !in known) remember(item.url, true) } else failed++
        if (!ok || cost > SLOW_MS) { holdUntil = clock.nowMillis() + HOLD_MS; pending = emptyList() }
        if (loaded + failed >= REPORT_EVERY) flush()
        pump()
    }

    /** 屏幕上的一张图开始加载 / 有了结果 */
    fun visibleStarted() { visible++ }

    fun visibleFinished(url: String, ok: Boolean) {
        visible = (visible - 1).coerceAtLeast(0)
        if (ok) {
            if (known[url] == true) used++
            remember(url, false)
        }
        pump()
    }

    /** 图片缓存被清空了，之前下过的不算数 */
    fun forget() { known.clear() }

    private fun pump() {
        if (!network.isOnline || memory.value != MemoryLevel.NORMAL) {
            pending = emptyList()
            _running.value = emptyList()
            return
        }
        val now = clock.nowMillis()
        if (visible > 0 || now < holdUntil) return
        starts = starts.filter { now - it < 60_000 }
        val limit = if (network.type.value == NetworkType.CELLULAR) PER_MINUTE / 2 else PER_MINUTE
        while (pending.isNotEmpty() && _running.value.size < PARALLEL && starts.size < limit) {
            val next = pending.first()
            pending = pending.drop(1)
            // 别的列表正在下同一张，或者刚刚已经显示过了
            if (next.url in known || _running.value.any { it.url == next.url }) continue
            starts = starts + now
            startedAt[next.url] = now
            _running.value = _running.value + next
        }
    }

    private fun remember(url: String, unused: Boolean) {
        known.remove(url)
        known[url] = unused
        if (known.size > KNOWN) known.remove(known.keys.first())
    }

    private fun flush() {
        report(loaded, used, failed)
        loaded = 0; used = 0; failed = 0
    }

    companion object {
        const val PARALLEL = 2
        const val PER_MINUTE = 60
        const val SLOW_MS = 4_000
        const val HOLD_MS = 30_000
        private const val KNOWN = 300
        private const val REPORT_EVERY = 30
    }
}

/** 看滑动方向决定要不要提前下载，每个列表一个 */
class PrefetchDirection {
    private var last = IntRange.EMPTY
    private var back = false

    /**
     * [visible] 是正在显示的第一项和最后一项，返回接下来要用的那一屏；往回滑时为空。
     * 两头都要看：往回滑时常常先在顶部多露出一张，底部那张还没有滑走。
     */
    fun ahead(visible: IntRange): IntRange {
        if (visible.isEmpty()) return IntRange.EMPTY
        // 位置没变是别的原因触发的（例如又加载了一页），方向也不变
        if (visible != last) back = !last.isEmpty() && (visible.first < last.first || visible.last < last.last)
        last = visible
        val screen = (visible.last - visible.first + 1).coerceAtMost(MAX_AHEAD)
        return if (back) IntRange.EMPTY else visible.last + 1..visible.last + screen
    }

    private companion object { const val MAX_AHEAD = 8 }
}
