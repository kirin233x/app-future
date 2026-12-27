package com.carai.app.core.tracker

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 露出不少于 [minRatio]（0~1）并连续 [minMillis] 才算看到了 */
data class ExposureRule(val minRatio: Float = 0.5f, val minMillis: Long = 1_000)

/**
 * 判断哪些内容真的被看到了。只管判断，怎么上报由 [onExposed] 决定：凑够 [BATCH] 条，或等 [FLUSH_MS] 后一次给出。
 * 页面里用 uikit 的 `rememberExposure` + `Modifier.exposure(..)`，不直接用它。
 *
 * 同一个内容 id 在一个实例里只算一次，要重新算就新建一个。[active] 为 false（切到后台、切走 Tab、有弹层）时重新计时。
 * 只能在 [scope] 所在的线程调用。
 */
class ExposureTracker(
    private val scope: CoroutineScope,
    private val rule: ExposureRule = ExposureRule(),
    /** 每次看够都马上回调，不等凑批，看过的再看到也算。要记下「当时是什么样子」（实验方案）时用，去重由它自己做 */
    private val onSeen: ((id: String) -> Unit)? = null,
    private val onExposed: (ids: List<String>) -> Unit,
) {
    /** 内容 id → 正在显示它的位置。循环轮播里同一张图会同时有两份 */
    private val shown = HashMap<String, MutableSet<Any>>()
    private val timers = HashMap<String, Job>()
    private val exposed = HashSet<String>()
    private val pending = ArrayList<String>()
    private var flushing: Job? = null

    var active: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) shown.keys.forEach(::startTimer) else {
                timers.values.forEach { it.cancel() }
                timers.clear()
                flush()
            }
        }

    /** [holder] 是显示这份内容的组件；离开组合时用 [ratio] = 0 再调一次 */
    fun update(holder: Any, id: String, ratio: Float) {
        val visible = ratio >= rule.minRatio
        val holders = shown[id]
        if (visible == (holders != null && holder in holders)) return
        if (visible) {
            shown.getOrPut(id) { HashSet() }.add(holder)
            startTimer(id)
        } else if (holders != null && holders.remove(holder) && holders.isEmpty()) {
            shown.remove(id)
            timers.remove(id)?.cancel()
        }
    }

    /** 离开页面前调用，不丢已经看到的 */
    fun flush() {
        flushing?.cancel()
        flushing = null
        if (pending.isEmpty()) return
        val ids = pending.toList()
        pending.clear()
        onExposed(ids)
    }

    private fun startTimer(id: String) {
        if (!active || id in timers || id in exposed && onSeen == null) return
        timers[id] = scope.launch {
            delay(rule.minMillis)
            timers.remove(id)
            onSeen?.invoke(id)
            if (!exposed.add(id)) return@launch
            pending += id
            if (pending.size >= BATCH) flush() else if (flushing == null) flushing = scope.launch { delay(FLUSH_MS); flushing = null; flush() }
        }
    }

    companion object {
        const val BATCH = 20
        const val FLUSH_MS = 3_000L
    }
}
