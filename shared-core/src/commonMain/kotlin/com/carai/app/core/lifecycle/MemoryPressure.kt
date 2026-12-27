package com.carai.app.core.lifecycle

import com.carai.app.core.log.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 内存紧张的程度。各端能给出哪几级见 docs/modules/util.md「内存压力」 */
enum class MemoryLevel(val id: String) {
    NORMAL("normal"),
    /** 有点紧：停掉可有可无的，预取、装饰动画 */
    LOW("low"),
    /** 再不让出内存就要被系统结束：看不见的图片也放掉 */
    CRITICAL("critical");

    companion object {
        fun of(id: String?): MemoryLevel? = entries.firstOrNull { it.id == id }
    }
}

/**
 * 内存压力 `core.memory`。系统只通知「紧张」，不通知「缓解」，所以 [HOLD_MS] 内没有新的通知就认为恢复了。
 *
 * 使用方看 [level] 决定让出什么，恢复后**等用到时再加载**，不要一恢复就全部重新请求。
 * 图片的内存缓存由三端的图片库自己响应系统通知，这里不管。
 */
class MemoryPressure {
    private val log = Logger("Memory")
    private val _level = MutableStateFlow(MemoryLevel.NORMAL)
    val level: StateFlow<MemoryLevel> = _level.asStateFlow()

    /** 用来计时恢复，进程级；启动后才有 */
    var scope: CoroutineScope? = null
    private var recovering: Job? = null

    /** 重复通知只延长时间；压力期间不会从 CRITICAL 降到 LOW，避免来回加载 */
    fun update(level: MemoryLevel) {
        if (level == MemoryLevel.NORMAL) return
        val scope = scope ?: return
        if (level > _level.value) {
            log.w("memory $level")
            _level.value = level
        }
        recovering?.cancel()
        recovering = scope.launch {
            delay(HOLD_MS)
            log.i("memory normal")
            _level.value = MemoryLevel.NORMAL
        }
    }

    companion object { const val HOLD_MS = 30_000L }
}
