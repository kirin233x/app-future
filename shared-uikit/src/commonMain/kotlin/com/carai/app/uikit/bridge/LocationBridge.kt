package com.carai.app.uikit.bridge

import com.carai.app.core.location.CoordType
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationException
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationProvider
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 定位 Module（异步）。三端 KRLocationModule：Android LocationManager / iOS CLLocationManager / 鸿蒙 geoLocationManager。
 * 只负责定位（权限由共享层 LocationService 先申请），一律返回 WGS84。
 *
 * `current` 参数 `{accuracy:"high|balanced|low", timeoutMs, maxCacheAgeMs}`
 * 回调 `{ok:true, latitude, longitude, accuracy, altitude, speed, time}` 或 `{ok:false, code:"timeout|unavailable|disabled|denied", message}`
 */
class LocationModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRLocationModule" }
}

class NativeLocationProvider : LocationProvider {
    override suspend fun current(options: LocationOptions): Location {
        val m = KuiklyPlatform.module<LocationModule>(LocationModule.MODULE_NAME)
        val params = jsonOf("accuracy" to options.accuracy.id, "timeoutMs" to options.timeoutMs, "maxCacheAgeMs" to options.maxCacheAgeMs)
        val r = withTimeoutOrNull(options.timeoutMs + 3000) { m.call("current", params) }
            ?: throw LocationException("timeout", "定位超时")
        if (!r.ok) throw LocationException(r.code, r.message)
        val d = r.data
        return Location(
            latitude = d.optDouble("latitude"),
            longitude = d.optDouble("longitude"),
            accuracy = d.optDouble("accuracy", -1.0),
            altitude = d.optDouble("altitude", 0.0),
            speed = d.optDouble("speed", 0.0),
            timeMillis = d.optLong("time"),
            coordType = CoordType.WGS84,
        )
    }
}
