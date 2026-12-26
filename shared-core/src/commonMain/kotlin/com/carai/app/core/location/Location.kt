package com.carai.app.core.location

import com.carai.app.core.i18n.tr
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 坐标系。原生定位返回 WGS84；国内地图（高德 / 腾讯）用 GCJ02，百度用 BD09 */
enum class CoordType { WGS84, GCJ02, BD09 }

enum class LocationAccuracy(val id: String) { HIGH("high"), BALANCED("balanced"), LOW("low") }

data class LocationOptions(
    val accuracy: LocationAccuracy = LocationAccuracy.BALANCED,
    val timeoutMs: Long = 10_000,
    /** 允许使用多久以内的缓存位置（毫秒），0 = 必须重新定位 */
    val maxCacheAgeMs: Long = 60_000,
    /** 返回的坐标系；原生 WGS84 会在共享层转换 */
    val coordType: CoordType = CoordType.GCJ02,
)

data class Location(
    val latitude: Double,
    val longitude: Double,
    /** 水平精度（米），未知为 -1 */
    val accuracy: Double = -1.0,
    val altitude: Double = 0.0,
    val speed: Double = 0.0,
    val timeMillis: Long = 0,
    val coordType: CoordType = CoordType.WGS84,
)

/** 定位失败（code：timeout / unavailable / disabled / unknown） */
class LocationException(val code: String, message: String) : Exception(message)

/**
 * 定位能力（SPI），生产实现：uikit 的 NativeLocationProvider → 原生 KRLocationModule
 * （Android LocationManager / iOS CoreLocation / 鸿蒙 geoLocationManager）。
 * 只负责定位本身，返回 WGS84；权限由 [LocationService] 处理。
 */
interface LocationProvider {
    suspend fun current(options: LocationOptions): Location
}

/**
 * 定位门面：自动申请权限 → 定位 → 坐标系转换 → 错误归一化。
 * ```
 * when (val r = location.current()) {
 *     is AppResult.Success -> show(r.value.latitude, r.value.longitude)
 *     is AppResult.Failure -> toast(r.error.userMessage)
 * }
 * ```
 */
class LocationService(
    private val provider: LocationProvider,
    private val permissions: PermissionManager,
) {
    var lastLocation: Location? = null
        private set

    suspend fun current(options: LocationOptions = LocationOptions()): AppResult<Location> {
        when (val p = permissions.require(Permission.LOCATION)) {
            is AppResult.Failure -> return p
            is AppResult.Success -> Unit
        }
        return try {
            val raw = provider.current(options)
            val converted = CoordinateConverter.convert(raw, options.coordType)
            lastLocation = converted
            AppResult.Success(converted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LocationException) {
            AppResult.Failure(AppError.Platform("location_${e.code}", locationMessage(e.code)))
        } catch (e: Throwable) {
            AppResult.Failure(AppError.Platform("location_unknown", e.message ?: tr("定位失败", "Couldn't get your location")))
        }
    }

    private fun locationMessage(code: String) = when (code) {
        "timeout" -> tr("定位超时，请到开阔地带重试", "Locating timed out. Try again in an open area.")
        "disabled" -> tr("系统定位服务未开启", "Location services are off")
        "unavailable" -> tr("暂时无法获取位置", "Location is not available right now")
        else -> tr("定位失败", "Couldn't get your location")
    }
}

/** 坐标系转换与距离计算（纯算法，国内地图通用公式） */
object CoordinateConverter {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323
    private const val X_PI = PI * 3000.0 / 180.0

    fun convert(location: Location, target: CoordType): Location {
        if (location.coordType == target) return location
        val (lat, lng) = when (location.coordType to target) {
            CoordType.WGS84 to CoordType.GCJ02 -> wgs84ToGcj02(location.latitude, location.longitude)
            CoordType.GCJ02 to CoordType.WGS84 -> gcj02ToWgs84(location.latitude, location.longitude)
            CoordType.GCJ02 to CoordType.BD09 -> gcj02ToBd09(location.latitude, location.longitude)
            CoordType.BD09 to CoordType.GCJ02 -> bd09ToGcj02(location.latitude, location.longitude)
            CoordType.WGS84 to CoordType.BD09 -> wgs84ToGcj02(location.latitude, location.longitude).let { gcj02ToBd09(it.first, it.second) }
            else -> bd09ToGcj02(location.latitude, location.longitude).let { gcj02ToWgs84(it.first, it.second) }
        }
        return location.copy(latitude = lat, longitude = lng, coordType = target)
    }

    /** 是否在中国境外（境外不做偏移） */
    fun outOfChina(lat: Double, lng: Double): Boolean = lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271

    fun wgs84ToGcj02(lat: Double, lng: Double): Pair<Double, Double> {
        if (outOfChina(lat, lng)) return lat to lng
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return (lat + dLat) to (lng + dLng)
    }

    fun gcj02ToWgs84(lat: Double, lng: Double): Pair<Double, Double> {
        if (outOfChina(lat, lng)) return lat to lng
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        return (lat * 2 - gLat) to (lng * 2 - gLng)
    }

    fun gcj02ToBd09(lat: Double, lng: Double): Pair<Double, Double> {
        val z = sqrt(lng * lng + lat * lat) + 0.00002 * sin(lat * X_PI)
        val theta = kotlin.math.atan2(lat, lng) + 0.000003 * cos(lng * X_PI)
        return (z * sin(theta) + 0.006) to (z * cos(theta) + 0.0065)
    }

    fun bd09ToGcj02(lat: Double, lng: Double): Pair<Double, Double> {
        val x = lng - 0.0065
        val y = lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * X_PI)
        val theta = kotlin.math.atan2(y, x) - 0.000003 * cos(x * X_PI)
        return (z * sin(theta)) to (z * cos(theta))
    }

    /** 两点球面距离（米，Haversine） */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371008.8
        val dLat = (lat2 - lat1) * PI / 180
        val dLng = (lng2 - lng1) * PI / 180
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(lat1 * PI / 180) * cos(lat2 * PI / 180) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * asin(sqrt(a))
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}

/** 单测 / 模拟器用：固定位置 */
class FakeLocationProvider(var location: Location = Location(22.5431, 113.9298, 20.0)) : LocationProvider {
    var error: LocationException? = null
    override suspend fun current(options: LocationOptions): Location = error?.let { throw it } ?: location
}
