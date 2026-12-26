package com.carai.app.host

import com.carai.app.ui.runtime.AppRuntime
import com.carai.app.ui.runtime.HostBridge

/**
 * 宿主需要实现的原生通道（iOS 里是 `SharedNativeHost` 协议，Android 是 Kotlin 接口，鸿蒙由 C 胶水实现）。
 *
 * - [call]：把调用转给同名原生 Module（KR*Module），[callback] 为 null 时是同步 / 只发不收，返回同步结果；
 *   非 null 时原生在主线程回调（可多次，如上传下载进度）
 * - [runOnMain]：把任务投递到主线程消息队列（总是异步，即使当前已在主线程）
 */
interface NativeHost {
    fun call(module: String, method: String, params: String, callback: ((String) -> Unit)?): String
    fun runOnMain(task: () -> Unit)
}

/**
 * 三端宿主的统一入口（「逻辑跨端、页面原生」）。在主线程调用，回调也在主线程。
 *
 * ```
 * // 启动（Application.onCreate / didFinishLaunching / EntryAbility.onCreate）
 * AppHost.start(host, """{"platform":"android","appVersion":"1.0.0",...}""")
 * // 谁拉起进程谁调用：打开界面 normal，后台收到推送 push，刷新小组件 widget，蓝牙 bluetooth。可以重复调
 * AppHost.launch("normal")
 * // 原生页面调用共享逻辑（接口清单：docs/modules/native-api.md）
 * AppHost.call("auth.login", """{"phone":"13800138000","code":"123456"}""") { json -> ... }
 * val id = AppHost.subscribe("session") { json -> 刷新 UI }
 * AppHost.cancel(id)
 * ```
 * Android 原生页面也可以直接用 Kotlin API：`AppRuntime.graph`（主线程 + `AppRuntime.scope`）。
 */
object AppHost {
    fun start(host: NativeHost, config: String) {
        AppRuntime.start(object : HostBridge {
            override fun call(module: String, method: String, params: String, callback: ((String) -> Unit)?) =
                host.call(module, method, params, callback)
            override fun runOnMain(task: () -> Unit) = host.runOnMain(task)
        }, config)
    }

    /** 进程为什么被拉起，只初始化用得到的部分（docs/modules/startup.md）。可以重复调用，执行过的不会再执行 */
    fun launch(reason: String) = AppRuntime.launch(reason)

    /** 调用共享逻辑接口，回调一次 `{ok:true, data}` / `{ok:false, code, message}` */
    fun call(api: String, params: String, callback: (String) -> Unit) = AppRuntime.api.call(api, params, callback)

    /** 订阅状态（立即推送当前值，之后每次变化推送），返回订阅 ID */
    fun subscribe(topic: String, callback: (String) -> Unit): Int = AppRuntime.api.subscribe(topic, callback)

    fun cancel(subscriptionId: Int) = AppRuntime.api.cancel(subscriptionId)
}
