package com.carai.app.core.bridge

import com.carai.app.core.i18n.i18n
import com.carai.app.core.bridge.protocol.NativeException
import com.carai.app.core.json.AppJson
import com.carai.app.core.json.toJsonElement
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.trace.span
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException

/**
 * 原生通道：共享层调用三端原生 Module（KR*Module）的唯一出口，协议见 docs/modules/bridge.md。
 *
 * 同一套原生 Module 有两条到达路径，平台能力（网络 / KV / 埋点…）不关心走哪条：
 * - **Kuikly 通道**（uikit `KuiklyChannel`）：在 Kuikly 页面的线程上，经 Kuikly Module 机制调用
 * - **宿主通道**（ui `HostChannel`）：宿主启动时注册的直连通道，原生页面 / 没有 Kuikly 页面时使用
 *
 * 参数与返回值一律是 JSON 字符串（或纯值字符串）。
 */
interface NativeChannel {
    /** 同步调用（KV、文件、加解密等毫秒级操作），返回字符串 */
    fun callSync(module: String, method: String, params: String = "{}"): String

    /** 异步、只发不收（埋点、状态栏、日志） */
    fun post(module: String, method: String, params: String = "{}")

    /**
     * 异步回调。[onEvent] 可能被调用多次（上传下载进度），返回 true 表示终态，通道随后释放回调。
     * 返回值：主动释放回调（取消请求时用；原生侧的取消需另调该 Module 的 cancel 方法）。
     */
    fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean): () -> Unit
}

/** 三端原生 Module 名（= iOS 类名 = Android / 鸿蒙注册名） */
object NativeModuleNames {
    const val KV = "KRKVModule"
    const val HTTP = "KRHttpModule"
    const val FILE = "KRFilesModule"
    const val TRACKER = "KRTrackerModule"
    const val PERMISSION = "KRPermissionModule"
    const val LOCATION = "KRLocationModule"
    const val CRYPTO = "KRCryptoModule"
    const val SYSTEM = "KRSystemModule"
    const val MEDIA = "KRMediaModule"
    const val BIOMETRIC = "KRBiometricModule"
    const val SECURE = "KRSecureModule"
    const val PUSH = "KRPushModule"
    const val SCAN = "KRScanModule"
    const val SOCKET = "KRSocketModule"
    const val DATABASE = "KRDatabaseModule"
    const val STORAGE = "KRStorageModule"
    const val AUDIO = "KRAudioModule"
    const val SHARE = "KRShareModule"
    const val DEVICE_KEY = "KRDeviceKeyModule"
    const val WIDGET = "KRWidgetModule"

    val all = listOf(KV, HTTP, FILE, TRACKER, PERMISSION, LOCATION, CRYPTO, SYSTEM, MEDIA, BIOMETRIC, SECURE, PUSH, SCAN, SOCKET, DATABASE, STORAGE, AUDIO, SHARE, DEVICE_KEY, WIDGET)
}

/** 构造参数 JSON：值为 null 的键会被省略 */
fun nativeArgs(vararg pairs: Pair<String, Any?>): String =
    pairs.filter { it.second != null }.toMap().toJsonElement().toString()

/** 解析原生返回的 JSON 对象；非法内容返回空对象 */
fun parseNativeObject(raw: String?): JsonObject =
    runCatching { AppJson.parseToJsonElement(raw.orEmpty()) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

/** 异步单次回调的结果：`{ok:true, ...}` / `{ok:false, code, message}` */
class NativeResult(val data: JsonObject) {
    val ok: Boolean
        get() = data["ok"].let { it is JsonPrimitive && (it.booleanOrNull == true || it.intOrNull == 1) }
    val code: String get() = str("code").ifBlank { "unknown" }
    val message: String get() = str("message").ifBlank { code }

    fun str(key: String): String = (data[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    fun double(key: String, default: Double = 0.0): Double = str(key).toDoubleOrNull() ?: default
    fun long(key: String, default: Long = 0): Long = str(key).toDoubleOrNull()?.toLong() ?: default
    operator fun get(key: String): JsonElement? = data[key]
}

/** 异步调用并挂起等待单次结果（原生未回调时由调用方用 withTimeout 兜底） */
suspend fun NativeChannel.await(module: String, method: String, params: String = "{}"): NativeResult =
    span("$module.$method", failed = { !it.ok }) {
        suspendCancellableCoroutine { cont ->
            val release = call(module, method, params) { raw ->
                if (cont.isActive) cont.resume(NativeResult(parseNativeObject(raw)))
                true
            }
            cont.invokeOnCancellation { release() }
        }
    }

/** 把没有响应、`{ok:false}`、不符合协议的回复都转成失败 */
internal suspend fun <T : Any> nativeResult(timeoutMs: Long, call: suspend () -> T): AppResult<T> = try {
    withTimeoutOrNull(timeoutMs) { call() }?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Platform("timeout", i18n("core_native_timeout")))
} catch (e: NativeException) {
    AppResult.Failure(AppError.Platform(e.code, e.message.orEmpty()))
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    AppResult.Failure(AppError.Unknown(e.message ?: e::class.simpleName.orEmpty(), e))
}

internal fun JsonElement?.primitiveContent(): String? = (this as? JsonPrimitive)?.contentOrNull

/** 不带引号的值（数字、布尔）；字符串返回 null */
internal fun JsonElement?.primitiveValue(): String? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull

internal fun JsonObject.stringMap(): Map<String, String> =
    entries.associate { (k, v) -> k to (v.primitiveContent() ?: v.toString()) }

internal fun JsonElement.contentList(): List<String> =
    (this as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.primitiveContent() } ?: emptyList()
