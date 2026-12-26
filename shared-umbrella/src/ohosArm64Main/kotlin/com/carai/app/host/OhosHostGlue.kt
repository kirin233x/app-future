@file:OptIn(ExperimentalForeignApi::class)

package com.carai.app.host

import com.carai.app.core.bridge.parseNativeObject
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cstr
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.experimental.ExperimentalNativeApi

/*
 * 鸿蒙：ArkTS ↔ Kotlin 的 C 胶水（ArkTS 不能直接实现 Kotlin 接口，所以经 N-API 中转）。
 * C 侧实现在 ohosApp/entry/src/main/cpp/host_bridge.cpp，ArkTS 封装在 ets/kuikly/host/AppHost.ets。
 *
 * C 函数签名（三处必须一致）：
 *   typedef const char *(*carai_host_call_fn)(const char *module, const char *method, const char *params, int32_t callbackId);
 *   typedef void (*carai_host_post_fn)(int32_t taskId);
 *   typedef void (*carai_api_reply_fn)(int32_t requestId, const char *json);
 *
 *   void    carai_host_start(const char *config, void *callFn, void *postFn, void *replyFn);
 *   void    carai_host_launch(const char *reason);
 *   void    carai_host_callback(int32_t callbackId, const char *data);   // 原生 Module 回调 → Kotlin
 *   void    carai_host_run_task(int32_t taskId);                         // 主线程执行 runOnMain 的任务
 *   void    carai_api_call(const char *api, const char *params, int32_t requestId);
 *   int32_t carai_api_subscribe(const char *topic, int32_t requestId);   // 推送经 replyFn(requestId, json)
 *   void    carai_api_cancel(int32_t subscriptionId);
 *
 * callbackId = 0 表示同步调用 / 只发不收。所有函数都在 ArkTS 主线程调用。
 */

private typealias HostCallFn = CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?, CPointer<ByteVar>?, Int) -> CPointer<ByteVar>?>
private typealias HostPostFn = CFunction<(Int) -> Unit>
private typealias ApiReplyFn = CFunction<(Int, CPointer<ByteVar>?) -> Unit>

private object OhosHost : NativeHost {
    var callFn: CPointer<HostCallFn>? = null
    var postFn: CPointer<HostPostFn>? = null
    var replyFn: CPointer<ApiReplyFn>? = null

    // 写时复制：runOnMain 可能在计时器线程调用
    private var callbacks: Map<Int, (String) -> Unit> = emptyMap()
    private var tasks: Map<Int, () -> Unit> = emptyMap()
    private var nextId = 1

    private fun newId(): Int = nextId++.also { if (nextId == Int.MAX_VALUE) nextId = 1 }

    override fun call(module: String, method: String, params: String, callback: ((String) -> Unit)?): String {
        val fn = callFn ?: return ""
        val id = if (callback != null) newId().also { callbacks = callbacks + (it to callback) } else 0
        return memScoped { fn(module.cstr.ptr, method.cstr.ptr, params.cstr.ptr, id)?.toKString().orEmpty() }
    }

    override fun runOnMain(task: () -> Unit) {
        val fn = postFn ?: return task()
        val id = newId()
        tasks = tasks + (id to task)
        fn(id)
    }

    fun onCallback(id: Int, data: String) {
        val cb = callbacks[id] ?: return
        // 进度事件保留回调，其它（单次结果 / complete / error）回调后释放
        val event = (parseNativeObject(data)["event"] as? JsonPrimitive)?.contentOrNull
        if (event != "progress") callbacks = callbacks - id
        cb(data)
    }

    fun runTask(id: Int) {
        val task = tasks[id] ?: return
        tasks = tasks - id
        task()
    }

    fun reply(requestId: Int, json: String) {
        val fn = replyFn ?: return
        memScoped { fn(requestId, json.cstr.ptr) }
    }
}

@OptIn(ExperimentalNativeApi::class)
@CName("carai_host_start")
fun caraiHostStart(config: CPointer<ByteVar>?, callFn: COpaquePointer?, postFn: COpaquePointer?, replyFn: COpaquePointer?) {
    OhosHost.callFn = callFn?.reinterpret()
    OhosHost.postFn = postFn?.reinterpret()
    OhosHost.replyFn = replyFn?.reinterpret()
    AppHost.start(OhosHost, config?.toKString().orEmpty())
}

@OptIn(ExperimentalNativeApi::class)
@CName("carai_host_launch")
fun caraiHostLaunch(reason: CPointer<ByteVar>?) = AppHost.launch(reason?.toKString().orEmpty())

@OptIn(ExperimentalNativeApi::class)
@CName("carai_host_callback")
fun caraiHostCallback(callbackId: Int, data: CPointer<ByteVar>?) = OhosHost.onCallback(callbackId, data?.toKString().orEmpty())

@OptIn(ExperimentalNativeApi::class)
@CName("carai_host_run_task")
fun caraiHostRunTask(taskId: Int) = OhosHost.runTask(taskId)

@OptIn(ExperimentalNativeApi::class)
@CName("carai_api_call")
fun caraiApiCall(api: CPointer<ByteVar>?, params: CPointer<ByteVar>?, requestId: Int) {
    AppHost.call(api?.toKString().orEmpty(), params?.toKString() ?: "{}") { OhosHost.reply(requestId, it) }
}

@OptIn(ExperimentalNativeApi::class)
@CName("carai_api_subscribe")
fun caraiApiSubscribe(topic: CPointer<ByteVar>?, requestId: Int): Int =
    AppHost.subscribe(topic?.toKString().orEmpty()) { OhosHost.reply(requestId, it) }

@OptIn(ExperimentalNativeApi::class)
@CName("carai_api_cancel")
fun caraiApiCancel(subscriptionId: Int) = AppHost.cancel(subscriptionId)
