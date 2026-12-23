package com.carai.app.android.host

import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.util.Locale

/**
 * 系统状态订阅（KRSystemModule.observe）：网络、深色、语言、字号。进程内只有共享层一个订阅者，重复订阅会替换前一个。
 * 只推送变化的字段，首次推送全部；一律在主线程回调。
 */
internal object SystemObserver {
    private var emit: ((JSONObject) -> Unit)? = null
    private var last: Map<String, String> = emptyMap()
    private var registered = false

    fun start(onChange: (JSONObject) -> Unit) = HostRuntime.runOnMain {
        emit = onChange
        last = emptyMap()
        register(HostRuntime.app)
        push(configState(HostRuntime.app.resources.configuration) + ("network" to currentNetwork(HostRuntime.app)))
    }

    fun stop() = HostRuntime.runOnMain { emit = null }

    private fun register(app: Application) {
        if (registered) return
        registered = true
        app.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = push(configState(newConfig))
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {}
        })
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
