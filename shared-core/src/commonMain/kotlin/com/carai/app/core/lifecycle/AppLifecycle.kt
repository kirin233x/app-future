package com.carai.app.core.lifecycle

import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App 前后台状态（由系统状态订阅驱动）。轮询、长连接在后台要停；回到前台按离开时长决定要不要刷新。
 * 页面自身的显示 / 隐藏是另一回事，用 BasePage 的 pageDidAppear / pageDidDisappear。
 */
class AppLifecycle(private val clock: AppClock) {
    private val _foreground = MutableStateFlow(true)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    private var leftAtMs = 0L
    private var leaving: List<() -> Unit> = emptyList()
    private var listeners: List<(awayMs: Long) -> Unit> = emptyList()

    /** 回到前台时回调，参数是离开的毫秒数；返回取消函数 */
    fun onReturn(listener: (awayMs: Long) -> Unit): () -> Unit {
        listeners = listeners + listener
        return { listeners = listeners - listener }
    }

    /** 切到后台时回调。随后进程可能被回收，只做很快的本地保存 */
    fun onLeave(listener: () -> Unit) { leaving = leaving + listener }

    fun update(foreground: Boolean) {
        if (foreground == _foreground.value) return
        _foreground.value = foreground
        val now = clock.now().toEpochMilliseconds()
        if (!foreground) { leftAtMs = now; leaving.forEach { it() }; return }
        val away = (now - leftAtMs).coerceAtLeast(0)
        listeners.forEach { it(away) }
    }
}
