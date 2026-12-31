package com.carai.app.android.host

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.carai.app.android.BuildConfig
import com.carai.app.android.module.KRCryptoModule
import com.carai.app.android.module.KRFilesModule
import com.carai.app.android.module.KRHttpModule
import com.carai.app.android.module.KRKVModule
import com.carai.app.android.module.KRLocationModule
import com.carai.app.android.module.KRPermissionModule
import com.carai.app.android.module.KRSystemModule
import com.carai.app.android.module.KRMediaModule
import com.carai.app.android.module.KRBiometricModule
import com.carai.app.android.module.KRTrackerModule
import com.carai.app.android.module.KRSecureModule
import com.carai.app.android.module.KRPushModule
import com.carai.app.android.module.KRScanModule
import com.carai.app.android.module.KRSocketModule
import com.carai.app.android.module.KRDatabaseModule
import com.carai.app.android.module.KRWidgetModule
import com.carai.app.android.module.KRDeviceKeyModule
import com.carai.app.android.module.KRShareModule
import com.carai.app.android.module.KRAudioModule
import com.carai.app.android.module.KRStorageModule
import com.carai.app.host.AppHost
import com.carai.app.host.NativeHost
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * 宿主运行时：进程级上下文 + 当前 Activity + 共享层的宿主通道。
 *
 * MainApplication.onCreate 里调用 [start]：初始化共享层（AppHost.start），此后原生页面与 Kuikly 页面共用同一个 AppGraph。
 * 原生 Module 在 Kuikly 之外被调用时（原生页面 / 启动阶段），用这里的 Context / Activity 兜底。
 */
object HostRuntime {
    lateinit var app: Application
        private set

    private var currentRef: WeakReference<Activity>? = null
    val currentActivity: Activity? get() = currentRef?.get()

    private val main = Handler(Looper.getMainLooper())

    fun start(application: Application) {
        app = application
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { currentRef = WeakReference(activity) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                currentRef = WeakReference(activity)
                // 第一个界面创建时才算正常启动；被推送、小组件在后台拉起时不会走到这里
                AppHost.launch("normal")
            }
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (currentRef?.get() === activity) currentRef = null
            }
        })
        application.registerActivityLifecycleCallbacks(PageStack.callbacks)
        AppHost.start(AndroidNativeHost, globalConfig(application).put("processStartMs", processStartMs()).toString())
    }

    /** 进程启动的时刻，用来统计冷启动耗时 */
    private fun processStartMs() = (System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())).toString()

    /** 全局配置：启动 AppRuntime 与每个 Kuikly 页面的 pageData 共用同一套键 */
    fun globalConfig(context: Context): JSONObject {
        val metrics = context.resources.displayMetrics
        return JSONObject().apply {
            put("platform", "android")
            put("osVersion", Build.VERSION.RELEASE)
            put("appVersion", BuildConfig.VERSION_NAME)
            put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("versionCode", BuildConfig.VERSION_CODE.toString())
            put("brand", Build.BRAND)
            put("channel", BuildConfig.CHANNEL)
            put("screenWidth", (metrics.widthPixels / metrics.density).toString())
            put("screenHeight", (metrics.heightPixels / metrics.density).toString())
            val system = SystemObserver.configState(context.resources.configuration)
            put("isDarkMode", system["dark"])
            put("language", system["language"])
            put("fontScale", system["fontScale"])
            put("apiBaseUrl", BuildConfig.API_BASE_URL)
            put("apiAccessKey", BuildConfig.API_ACCESS_KEY)
            put("apiSecretKey", BuildConfig.API_SECRET_KEY)
            put("useMockApi", BuildConfig.USE_MOCK_API.toString())
            put("realApis", BuildConfig.REAL_APIS)
            put("debug", BuildConfig.DEBUG.toString())
            put("llmBaseUrl", BuildConfig.LLM_BASE_URL)
            put("llmApiKey", BuildConfig.LLM_API_KEY)
            put("llmModel", BuildConfig.LLM_MODEL)
        }
    }

    /** 已在主线程时直接执行（Module 内部用） */
    fun runOnMain(task: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) task() else main.post(task)
    }

    /** 总是投递到主线程消息队列（协程调度器用：dispatch 不能同步执行任务） */
    fun postToMain(task: () -> Unit) {
        main.post(task)
    }
}

/**
 * 宿主通道：共享层不经 Kuikly 直接调用原生 Module（与 Kuikly 页面用的是同一批 KR*Module 类）。
 * 新增原生 Module 时，在 [factories] 和 KuiklyRenderActivity.registerExternalModule 两处登记。
 */
object AndroidNativeHost : NativeHost {
    private val factories: Map<String, () -> KuiklyRenderBaseModule> = mapOf(
        KRKVModule.MODULE_NAME to ::KRKVModule,
        KRHttpModule.MODULE_NAME to ::KRHttpModule,
        KRFilesModule.MODULE_NAME to ::KRFilesModule,
        KRTrackerModule.MODULE_NAME to ::KRTrackerModule,
        KRPermissionModule.MODULE_NAME to ::KRPermissionModule,
        KRLocationModule.MODULE_NAME to ::KRLocationModule,
        KRCryptoModule.MODULE_NAME to ::KRCryptoModule,
        KRSystemModule.MODULE_NAME to ::KRSystemModule,
        KRMediaModule.MODULE_NAME to ::KRMediaModule,
        KRBiometricModule.MODULE_NAME to ::KRBiometricModule,
        KRSecureModule.MODULE_NAME to ::KRSecureModule,
        KRPushModule.MODULE_NAME to ::KRPushModule,
        KRScanModule.MODULE_NAME to ::KRScanModule,
        KRSocketModule.MODULE_NAME to ::KRSocketModule,
        KRDatabaseModule.MODULE_NAME to ::KRDatabaseModule,
        KRWidgetModule.MODULE_NAME to ::KRWidgetModule,
        KRDeviceKeyModule.MODULE_NAME to ::KRDeviceKeyModule,
        KRShareModule.MODULE_NAME to ::KRShareModule,
        KRAudioModule.MODULE_NAME to ::KRAudioModule,
        KRStorageModule.MODULE_NAME to ::KRStorageModule,
    )
    private val instances = java.util.concurrent.ConcurrentHashMap<String, KuiklyRenderBaseModule>()

    override fun call(module: String, method: String, params: String, callback: ((String) -> Unit)?): String {
        val m = instances.getOrPut(module) { factories[module]?.invoke() ?: return "" }
        val cb: ((Any?) -> Unit)? = callback?.let { c -> { data: Any? -> c(data?.toString() ?: "") } }
        val result = m.call(method, params, cb)
        return result?.toString() ?: ""
    }

    override fun runOnMain(task: () -> Unit) = HostRuntime.postToMain(task)
}
