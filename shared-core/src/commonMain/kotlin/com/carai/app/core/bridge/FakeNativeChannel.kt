package com.carai.app.core.bridge

/**
 * 单测用的原生通道：按 `模块.方法` 注册处理函数，并记录所有调用。
 * ```
 * val ch = FakeNativeChannel()
 *     .onSync("KRKVModule.get") { "42" }
 *     .onAsync("KRPermissionModule.request") { _, emit -> emit("""{"ok":true,"status":"granted"}""") }
 * ```
 */
class FakeNativeChannel : NativeChannel {
    data class Call(val module: String, val method: String, val params: String)

    val calls = mutableListOf<Call>()
    private val sync = HashMap<String, (String) -> String>()
    private val async = HashMap<String, (String, (String) -> Unit) -> Unit>()

    fun onSync(key: String, handler: (params: String) -> String) = apply { sync[key] = handler }
    fun onAsync(key: String, handler: (params: String, emit: (String) -> Unit) -> Unit) = apply { async[key] = handler }

    fun callsOf(module: String, method: String) = calls.filter { it.module == module && it.method == method }

    override fun callSync(module: String, method: String, params: String): String {
        calls += Call(module, method, params)
        return sync["$module.$method"]?.invoke(params) ?: ""
    }

    override fun post(module: String, method: String, params: String) {
        calls += Call(module, method, params)
    }

    override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean): () -> Unit {
        calls += Call(module, method, params)
        var done = false
        async["$module.$method"]?.invoke(params) { if (!done) done = onEvent(it) }
        return { done = true }
    }
}
