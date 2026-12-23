package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** 一次命令式弹窗（confirm / prompt / actionSheet）。[ui] 里用户选择后调用 [answer] */
@Stable
internal class OverlayRequest<T>(
    private val fallback: T,
    private val onResult: (T) -> Unit,
    val ui: @Composable (request: OverlayRequest<T>, visible: Boolean, onHidden: () -> Unit) -> Unit,
) {
    var answered by mutableStateOf(false)
        private set
    var shown = false

    fun answer(value: T) {
        if (answered) return
        answered = true
        onResult(value)
    }

    fun cancel() = answer(fallback)

    @Composable
    fun Content(visible: Boolean, onHidden: () -> Unit) = ui(this, visible, onHidden)
}

/**
 * 命令式弹窗的队列：连续调用时逐个弹出；前一个给出结果后立刻弹下一个，两者的退场与进场重叠。
 * 每个请求必定得到结果：用户选择、协程取消、页面销毁都会走到 answer，不会有协程一直挂着。
 */
@Stable
internal class OverlayRequests {
    private val queue = mutableStateListOf<OverlayRequest<*>>()
    private var closed = false

    fun add(request: OverlayRequest<*>) {
        if (closed) request.cancel() else queue.add(request)
    }

    suspend fun <T> await(fallback: T, ui: @Composable (OverlayRequest<T>, Boolean, () -> Unit) -> Unit): T =
        suspendCancellableCoroutine { cont ->
            val request = OverlayRequest(fallback, { if (cont.isActive) cont.resume(it) }, ui)
            add(request)
            cont.invokeOnCancellation {
                request.cancel()
                if (!request.shown) queue.remove(request)
            }
        }

    fun close() {
        closed = true
        queue.toList().forEach { it.cancel() }
        queue.clear()
    }

    @Composable
    fun Content() {
        val current = queue.firstOrNull { !it.answered }
        queue.forEach { request ->
            key(request) {
                val visible = request === current
                if (visible) request.shown = true
                request.Content(visible) { queue.remove(request) }
            }
        }
    }
}
