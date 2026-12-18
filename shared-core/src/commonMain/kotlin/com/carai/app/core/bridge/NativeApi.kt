package com.carai.app.core.bridge

import com.carai.app.core.json.toJsonElement
import com.carai.app.core.json.toKotlin
import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * 给原生页面用的共享逻辑入口（「逻辑跨端、页面原生」）。协议是 JSON，三端一致：
 *
 * - 调用：`call(api, paramsJson, callback)` → 回调一次 `{ok:true, data}` 或 `{ok:false, code, message}`
 * - 订阅：`subscribe(topic, callback)` → 立即推送当前值，之后每次变化推送一次 `{ok:true, data}`；`cancel(id)` 取消
 *
 * 业务通过 [register] / [topic] 增加接口（domain 的 NativeEndpoints 里登记），宿主侧不用改任何胶水代码。
 * 所有回调都在 [scope] 的线程上执行（生产环境是宿主主线程）。
 */
class NativeApi {
    private val log = Logger("NativeApi")
    private var handlers: Map<String, suspend (NativeParams) -> Any?> = emptyMap()
    private var topics: Map<String, () -> Flow<Any?>> = emptyMap()
    private var subscriptions: Map<Int, Job> = emptyMap()
    private var nextId = 1

    /** 执行调用的协程作用域（由 AppRuntime 设置为宿主主线程作用域） */
    var scope: CoroutineScope? = null

    val apis: Set<String> get() = handlers.keys
    val topicNames: Set<String> get() = topics.keys

    /** 登记接口。处理函数可返回：AppResult（失败转为错误回调）、Unit / null（data 为 null）、JsonElement、Map / List / 基础类型 */
    fun register(name: String, handler: suspend (NativeParams) -> Any?) {
        handlers = handlers + (name to handler)
    }

    /** 登记订阅主题（通常是 StateFlow 映射出来的值） */
    fun topic(name: String, source: () -> Flow<Any?>) {
        topics = topics + (name to source)
    }

    fun call(api: String, params: String, callback: (String) -> Unit) {
        val handler = handlers[api] ?: return callback(fail("not_found", "未知接口：$api"))
        val s = scope ?: return callback(fail("not_started", "AppRuntime 未启动"))
        s.launch {
            val reply = try {
                toReply(handler(NativeParams(parseNativeObject(params))))
            } catch (e: CancellationException) {
                throw e
            } catch (e: NativeApiException) {
                fail(e.code, e.message)
            } catch (e: Throwable) {
                log.e("$api 失败", e)
                fail("error", e.message ?: "调用失败")
            }
            callback(reply)
        }
    }

    /** 返回订阅 ID；未知主题返回 0 并回调一次错误 */
    fun subscribe(topic: String, callback: (String) -> Unit): Int {
        val source = topics[topic] ?: run { callback(fail("not_found", "未知主题：$topic")); return 0 }
        val s = scope ?: run { callback(fail("not_started", "AppRuntime 未启动")); return 0 }
        val id = nextId++
        val job = s.launch {
            source().distinctUntilChanged().collect { callback(ok(it.toReplyData())) }
        }
        subscriptions = subscriptions + (id to job)
        return id
    }

    fun cancel(subscriptionId: Int) {
        subscriptions[subscriptionId]?.cancel()
        subscriptions = subscriptions - subscriptionId
    }

    private fun toReply(value: Any?): String = when (value) {
        is AppResult.Failure -> fail(value.error.code, value.error.userMessage)
        is AppResult.Success<*> -> ok(value.value.toReplyData())
        else -> ok(value.toReplyData())
    }

    private fun Any?.toReplyData(): JsonElement = when (this) {
        null, Unit -> JsonNull
        else -> toJsonElement()
    }

    private fun ok(data: JsonElement): String = buildJsonObject {
        put("ok", true)
        put("data", data)
    }.toString()

    companion object {
        fun fail(code: String, message: String): String = buildJsonObject {
            put("ok", false)
            put("code", code)
            put("message", message)
        }.toString()

        /** AppError → 错误码（原生按码处理：unauthorized 跳登录、network 提示重试…） */
        val AppError.code: String
            get() = when (this) {
                is AppError.Network -> "network"
                is AppError.Http -> "http_$status"
                is AppError.Business -> "business_$code"
                is AppError.Unauthorized -> "unauthorized"
                is AppError.Parse -> "parse"
                is AppError.Validation -> "validation"
                is AppError.PermissionDenied -> "permission_denied"
                is AppError.Platform -> code
                is AppError.Cancelled -> "cancelled"
                is AppError.Unknown -> "unknown"
            }
    }
}

/** 接口参数 */
class NativeParams(val raw: JsonObject) {
    fun str(key: String): String = strOrNull(key) ?: throw NativeApiException("invalid_params", "缺少参数：$key")
    fun strOrNull(key: String): String? = (raw[key] as? JsonPrimitive)?.contentOrNull
    fun int(key: String, default: Int = 0): Int = strOrNull(key)?.toDoubleOrNull()?.toInt() ?: default
    fun long(key: String, default: Long = 0): Long = strOrNull(key)?.toDoubleOrNull()?.toLong() ?: default
    fun bool(key: String, default: Boolean = false): Boolean = (raw[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.contentOrNull == "1") } ?: default
    fun obj(key: String): JsonObject = raw[key] as? JsonObject ?: JsonObject(emptyMap())
    /** 把某个对象参数转成 Map（值为 String / Long / Double / Boolean / Map / List） */
    fun map(key: String): Map<String, Any?> = obj(key).mapValues { (_, v) -> v.toKotlin() }
}

class NativeApiException(val code: String, override val message: String) : Exception(message)
