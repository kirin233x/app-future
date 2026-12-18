package com.carai.app.android.module

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/**
 * 定位 Module（系统 LocationManager，返回 WGS84）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * 国内需要更高精度 / 逆地理编码时，可在这里换成高德 / 腾讯定位 SDK，协议不变。
 */
class KRLocationModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        if (method != "current") return super.call(method, params, callback)
        val a = ModuleSupport.args(params)
        current(a.optString("accuracy", "balanced"), a.optLong("timeoutMs", 10_000), a.optLong("maxCacheAgeMs", 60_000), callback)
        return null
    }

    @SuppressLint("MissingPermission")
    private fun current(accuracy: String, timeoutMs: Long, maxCacheAgeMs: Long, callback: ((Any?) -> Unit)?) {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return ModuleSupport.reply(callback, ModuleSupport.fail("unavailable", "定位服务不可用"))
        val providers = lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
        if (providers.isEmpty()) return ModuleSupport.reply(callback, ModuleSupport.fail("disabled", "请打开系统定位开关"))
        try {
            val cached = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (cached != null && System.currentTimeMillis() - cached.time <= maxCacheAgeMs) {
                return ModuleSupport.reply(callback, toJson(cached))
            }
            val ordered = if (accuracy == "high") providers.sortedByDescending { it == LocationManager.GPS_PROVIDER }
            else providers.sortedByDescending { it == LocationManager.NETWORK_PROVIDER }
            val main = Handler(Looper.getMainLooper())
            var done = false
            lateinit var listener: LocationListener
            val timeout = Runnable {
                if (!done) {
                    done = true
                    lm.removeUpdates(listener)
                    ModuleSupport.reply(callback, cached?.let { toJson(it) } ?: ModuleSupport.fail("timeout", "定位超时"))
                }
            }
            listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (done) return
                    done = true
                    main.removeCallbacks(timeout)
                    lm.removeUpdates(this)
                    ModuleSupport.reply(callback, toJson(location))
                }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            ordered.forEach { lm.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) }
            main.postDelayed(timeout, timeoutMs)
        } catch (e: SecurityException) {
            ModuleSupport.reply(callback, ModuleSupport.fail("denied", "没有定位权限"))
        }
    }

    private fun toJson(l: Location) = ModuleSupport.ok(
        "latitude" to l.latitude, "longitude" to l.longitude,
        "accuracy" to (if (l.hasAccuracy()) l.accuracy.toDouble() else -1.0),
        "altitude" to l.altitude, "speed" to l.speed.toDouble(), "time" to l.time,
    )

    companion object { const val MODULE_NAME = "KRLocationModule" }
}
