package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.carai.app.core.overlay.PromptQueue
import com.carai.app.core.overlay.PromptRule
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** 一次命令式弹窗（confirm / prompt / actionSheet）。[ui] 里用户选择后调用 [answer] */
@Stable
internal class OverlayRequest<T>(
    private val fallback: T,
    private val onResult: (T) -> Unit,
    rule: PromptRule = PromptRule(),
    val ui: @Composable (request: OverlayRequest<T>, visible: Boolean, onHidden: () -> Unit) -> Unit,
) {
    internal val entry = PromptQueue.Entry(rule, ::cancel)
    internal var onAnswered: () -> Unit = {}
    private var answered = false

    fun answer(value: T) {
        if (answered) return
        answered = true
        onResult(value)
        onAnswered()
    }

    fun cancel() = answer(fallback)

    @Composable
    fun Content(visible: Boolean, onHidden: () -> Unit) = ui(this, visible, onHidden)
}

/**
 * 命令式弹窗的显示：谁先谁后由 [PromptQueue] 决定；前一个给出结果后立刻弹下一个，两者的退场与进场重叠。
 * 每个请求必定得到结果：用户选择、让位、协程取消、页面销毁都会走到 answer，不会有协程一直挂着。
 */
@Stable
internal class OverlayRequests {
    /** 显示过的要等退场动画结束才移除 */
    private val alive = mutableStateListOf<OverlayRequest<*>>()
    private var current by mutableStateOf<PromptQueue.Entry?>(null)
    private val queue = PromptQueue { sync() }

    private fun sync() { current = queue.current }

    fun setPageVisible(visible: Boolean) { queue.pageVisible = visible }

    fun add(request: OverlayRequest<*>) {
        request.onAnswered = {
            if (!request.entry.shown) alive.remove(request)
            queue.answered(request.entry)
        }
        alive.add(request)
        queue.add(request.entry)
    }

    suspend fun <T> await(fallback: T, rule: PromptRule = PromptRule(), ui: @Composable (OverlayRequest<T>, Boolean, () -> Unit) -> Unit): T =
        suspendCancellableCoroutine { cont ->
            val request = OverlayRequest(fallback, { if (cont.isActive) cont.resume(it) }, rule, ui)
            add(request)
            cont.invokeOnCancellation { request.cancel() }
        }

    fun close() {
        queue.close()
        alive.clear()
    }

    @Composable
    fun Content() {
        alive.forEach { request ->
            if (request.entry.shown) key(request) { request.Content(request.entry === current) { alive.remove(request) } }
        }
    }
}
