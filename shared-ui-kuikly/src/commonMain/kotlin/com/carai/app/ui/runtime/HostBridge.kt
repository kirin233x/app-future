package com.carai.app.ui.runtime

import com.carai.app.core.bridge.NativeChannel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlin.coroutines.CoroutineContext

/**
 * 宿主直连通道：宿主在启动时实现并传给 [AppRuntime.start]（三端通过 shared-umbrella 的 AppHost 传入）。
 *
 * - [call]：把调用转给同名原生 Module（与 Kuikly 页面用的是同一批 KR*Module 实例逻辑），
 *   [callback] 为 null 表示同步调用 / 只发不收，返回值即同步结果；非 null 时原生可多次回调。
 * - [runOnMain]：投递到宿主主线程执行（必须异步投递，不能就地执行：它是协程调度器）。原生页面发起的共享逻辑都跑在主线程（见 docs/guide/native-page.md「线程」）。
 */
interface HostBridge {
    fun call(module: String, method: String, params: String, callback: ((String) -> Unit)?): String
    fun runOnMain(task: () -> Unit)
}

/** [HostBridge] → core 的 [NativeChannel] */
class HostChannel(private val host: HostBridge) : NativeChannel {
    override fun callSync(module: String, method: String, params: String): String = host.call(module, method, params, null)

    override fun post(module: String, method: String, params: String) {
        host.call(module, method, params, null)
    }

    override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean): () -> Unit {
        var done = false
        host.call(module, method, params) { data -> if (!done) done = onEvent(data) }
        return { done = true }
    }
}

/** 协程调度到宿主主线程（delay 由 kotlinx 的默认计时器负责，到点后再派发回来） */
class HostDispatcher(private val host: HostBridge) : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = host.runOnMain { block.run() }
}
