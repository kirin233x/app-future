package com.carai.app.android.host

import android.provider.Settings
import android.os.Looper
import android.os.Handler
import android.os.Bundle
import android.database.ContentObserver
import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.view.accessibility.AccessibilityManager
import org.json.JSONObject
import java.util.Locale

/**
 * 系统状态订阅（KRSystemModule.observe）：网络、深色、语言、字号、减弱动效、读屏、前后台、内存紧张。进程内只有共享层一个订阅者，重复订阅会替换前一个。
 * 只推送变化的字段，首次推送全部；一律在主线程回调。
 */
internal object SystemObserver {
    private var emit: ((JSONObject) -> Unit)? = null
    private var last: Map<String, String> = emptyMap()
    private var registered: Application? = null

    fun start(onChange: (JSONObject) -> Unit) = HostRuntime.runOnMain {
        emit = onChange
        last = emptyMap()
        register(HostRuntime.app)
        push(configState(HostRuntime.app.resources.configuration) + mapOf("network" to currentNetwork(HostRuntime.app), "reduceMotion" to reduceMotion(HostRuntime.app), "screenReader" to screenReader(HostRuntime.app)))
    }

    fun stop() = HostRuntime.runOnMain { emit = null }

    private fun register(app: Application) {
        if (registered === app) return
        registered = app
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = push(configState(newConfig))
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = memory("critical")
            override fun onTrimMemory(level: Int) {
                memoryLevel(level)?.let(::memory)
            }
        })
        app.registerActivityLifecycleCallbacks(foreground)
        // 「移除动画」没有广播，监听设置项
        runCatching {
            app.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = push(mapOf("reduceMotion" to reduceMotion(app)))
            })
        }
        accessibility(app)?.addTouchExplorationStateChangeListener { push(mapOf("screenReader" to screenReader(app))) }
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        // 部分机型在回调数超限时抛 RuntimeException；拿不到网络事件只影响离线提示，不能影响启动
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = network(typeOf(caps))
                override fun onLost(network: Network) = network("none")
                private fun network(type: String) = HostRuntime.runOnMain { push(mapOf("network" to type)) }
            })
        }
    }

    private fun accessibility(context: Context) = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    /** 和 Kuikly 判断读屏的条件一致：密码管理器等也算无障碍服务，但不需要名称和焦点 */
    private fun screenReader(context: Context): String = if (accessibility(context)?.run { isEnabled && isTouchExplorationEnabled } == true) "1" else "0"

    private fun reduceMotion(context: Context): String =
        if (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) "1" else "0"

    /** 前后台：有可见的 Activity 就算前台。页面跳转时新页先 start、旧页后 stop，不会误报 */
    private val foreground = object : Application.ActivityLifecycleCallbacks {
        private val visible = HashSet<Activity>()
        override fun onActivityStarted(activity: Activity) { visible += activity; push(mapOf("foreground" to "1")) }
        override fun onActivityStopped(activity: Activity) {
            visible -= activity
            if (visible.isEmpty() && !activity.isChangingConfigurations) push(mapOf("foreground" to "0"))
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /** 是事件不是状态：同一级再次出现也要告诉共享层 */
    private fun memory(level: String) {
        emit?.invoke(JSONObject(mapOf("event" to "progress", "memory" to level)))
    }

    /** Android 14 起前台不再收到 RUNNING_*，只剩退到后台后的几级；界面刚隐藏（UI_HIDDEN）不代表内存紧张 */
    @Suppress("DEPRECATION")
    fun memoryLevel(trim: Int): String? = when (trim) {
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, ComponentCallbacks2.TRIM_MEMORY_MODERATE, ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "critical"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "low"
        else -> null
    }

    private fun push(state: Map<String, String>) {
        val changed = state.filter { (k, v) -> last[k] != v }
        val target = emit ?: return
        if (changed.isEmpty()) return
        last = last + changed
        // 事件名固定为 progress：鸿蒙宿主通道收到其它事件会释放回调，三端保持一致
        target(JSONObject(changed + ("event" to "progress")))
    }

    fun configState(c: Configuration): Map<String, String> = mapOf(
        "dark" to if (c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) "1" else "0",
        "language" to (c.locales.get(0) ?: Locale.getDefault()).toLanguageTag(),
        "fontScale" to c.fontScale.toString(),
    )

    fun currentNetwork(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "unknown"
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() ?: return "none"
        return typeOf(caps)
    }

    private fun typeOf(caps: NetworkCapabilities): String = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "unknown"
        else -> "none"
    }
}
