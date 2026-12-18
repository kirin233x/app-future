package com.carai.app.uikit.bridge

import com.carai.app.core.json.toJsonElement
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 所有自定义原生 Module 的基类，统一三种调用方式（协议见 docs/modules/bridge.md）：
 *
 * | 方式 | 方法 | 适用 |
 * |---|---|---|
 * | 同步 | [callSync] | 毫秒级操作（KV、文件、加解密）。鸿蒙上运行在 Kuikly 线程 |
 * | 异步单次回调 | [call] | 权限、定位等；结果统一 `{ok:true,...}` / `{ok:false,code,message}` |
 * | 异步多次回调 | [stream] | 上传下载进度：`{event:"progress"|"complete"|"error",...}` |
 * | 只发不收 | [post] | 埋点、状态栏等 |
 *
 * 必须在 Kuikly 线程调用（Compose 协程默认就是）。
 */
abstract class BridgeModule : Module() {

    fun callSync(method: String, params: JSONObject = JSONObject()): String =
        syncToNativeMethod(method, params, null)

    fun post(method: String, params: JSONObject = JSONObject()) {
        asyncToNativeMethod(method, params, null)
    }

    /** 异步调用并挂起等待结果；原生未回调时由调用方用 withTimeout 兜底 */
    suspend fun call(method: String, params: JSONObject = JSONObject()): BridgeResult =
        suspendCancellableCoroutine { cont ->
            asyncToNativeMethod(method, params) { data ->
                if (cont.isActive) cont.resume(BridgeResult(data ?: JSONObject()))
            }
        }

    /**
     * 多次回调。[onEvent] 返回 true 表示终态（complete / error），随后释放回调。
     * 返回取消函数：释放回调（原生侧取消需另外调用该 Module 的 cancel 方法）。
     */
    fun stream(method: String, params: JSONObject, onEvent: (JSONObject) -> Boolean): () -> Unit {
        var ref: com.tencent.kuikly.core.module.CallbackRef? = null
        var finished = false
        val rv = toNative(keepCallbackAlive = true, methodName = method, param = params.toString(), callback = { data ->
            if (!finished && onEvent(data ?: JSONObject())) {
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

/** 异步调用的统一结果包装 */
class BridgeResult(val data: JSONObject) {
    val ok: Boolean get() = data.optBoolean("ok", false) || data.optInt("ok", 0) == 1
    val code: String get() = data.optString("code").ifBlank { "unknown" }
    val message: String get() = data.optString("message").ifBlank { code }
}

/** Map / List → Kuikly JSONObject（经 kotlinx JsonElement 中转，保证类型一致） */
fun Map<String, Any?>.toKJson(): JSONObject = JSONObject(toJsonElement().toString())

fun jsonOf(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply {
    pairs.forEach { (k, v) ->
        when (v) {
            null -> Unit
            is Map<*, *> -> @Suppress("UNCHECKED_CAST") put(k, (v as Map<String, Any?>).toKJson())
            is List<*> -> put(k, JSONArray(v.toJsonElement().toString()))
            else -> put(k, v)
        }
    }
}

fun JSONObject.toStringMap(): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    keySet().forEach { out[it] = optString(it) }
    return out
}
