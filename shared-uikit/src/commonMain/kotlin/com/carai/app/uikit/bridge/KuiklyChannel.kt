package com.carai.app.uikit.bridge

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeModuleNames
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 通用的 Kuikly 自定义 Module：只负责把调用原样转给同名原生 Module（KR*Module）。
 * 8 个原生 Module 共用这一个类，协议由 core 的 Native* 实现定义（docs/modules/bridge.md）。
 */
class ChannelModule(private val name: String) : Module() {
    override fun moduleName(): String = name

    fun sync(method: String, params: String): String = syncToNativeMethod(method, JSONObject(params), null)

    fun post(method: String, params: String) = asyncToNativeMethod(method, JSONObject(params), null)

    fun call(method: String, params: String, onEvent: (String) -> Boolean): () -> Unit {
        var ref: String? = null
        var finished = false
        val rv = toNative(keepCallbackAlive = true, methodName = method, param = params, callback = { data ->
            if (!finished && onEvent(data?.toString() ?: "{}")) {
                finished = true
                ref?.let { removeCallback(it) }
            }
        }, syncCall = false)
        ref = rv.callbackRef
        if (finished) ref?.let { removeCallback(it) }
        return {
            if (!finished) {
                finished = true
                ref?.let { removeCallback(it) }
            }
        }
    }
}

/** Kuikly 通道：在 Kuikly 线程上经页面的 [ChannelModule] 调原生：带回调的走存活最久的页面，其余走栈顶页面（原因见 [KuiklyPlatform]） */
object KuiklyChannel : NativeChannel {
    private fun m(name: String): ChannelModule = KuiklyPlatform.module(name)
    override fun callSync(module: String, method: String, params: String) = m(module).sync(method, params)
    override fun post(module: String, method: String, params: String) = m(module).post(method, params)
    override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean) =
        KuiklyPlatform.longLivedModule<ChannelModule>(module).call(method, params, onEvent)
}

/**
 * 按调用线程选路的通道（生产环境平台能力用的就是它）：
 * - 在 Kuikly 线程（Kuikly 页面里的协程 / 回调）→ [KuiklyChannel]
 * - 其它线程（原生页面经 NativeApi 调用、App 启动时、宿主主线程）→ 宿主通道 [hostChannel]
 *
 * 宿主通道由 ui 模块的 AppRuntime.start 注册；宿主没注册时退回 Kuikly 通道（只支持 Kuikly 页面）。
 */
object RoutingChannel : NativeChannel {
    var hostChannel: NativeChannel? = null

    val current: NativeChannel
        get() = if (KuiklyPlatform.isOnKuiklyThread()) KuiklyChannel else hostChannel ?: KuiklyChannel

    override fun callSync(module: String, method: String, params: String) = current.callSync(module, method, params)
    override fun post(module: String, method: String, params: String) = current.post(module, method, params)
    override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean) =
        current.call(module, method, params, onEvent)
}

/** 页面需要注册的全部自定义 Module（BasePage.createExternalModules 使用） */
object NativeModules {
    fun create(): Map<String, Module> = NativeModuleNames.all.associateWith { ChannelModule(it) }
}
