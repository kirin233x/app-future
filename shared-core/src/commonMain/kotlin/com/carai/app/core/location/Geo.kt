package com.carai.app.core.location

import com.carai.app.core.i18n.tr
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** 地理计算（纯 Kotlin）。两个点必须是同一坐标系 */
object Geo {
    /** 球面距离（米） */
    fun distanceMeters(from: Location, to: Location): Double =
        CoordinateConverter.distanceMeters(from.latitude, from.longitude, to.latitude, to.longitude)

    /** 球面距离（米），经纬度版本 */
    fun distanceMeters(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Double =
        CoordinateConverter.distanceMeters(fromLat, fromLng, toLat, toLng)

    /** 方位角：从 [from] 看 [to] 的方向，正北 0°，顺时针 0..360（寻车箭头） */
    fun bearingDegrees(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Double {
        val lat1 = fromLat * PI / 180
        val lat2 = toLat * PI / 180
        val dLng = (toLng - fromLng) * PI / 180
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return normalize(atan2(y, x) * 180 / PI)
    }

    fun bearingDegrees(from: Location, to: Location): Double = bearingDegrees(from.latitude, from.longitude, to.latitude, to.longitude)

    /** 相对方向：手机朝向 [headingDegrees] 时，箭头应旋转的角度（0..360） */
    fun relativeBearing(bearing: Double, headingDegrees: Double): Double = normalize(bearing - headingDegrees)

    /** 八方位文字：「东北」/「NE」 */
    fun directionName(bearing: Double): String {
        val names = tr("北,东北,东,东南,南,西南,西,西北", "N,NE,E,SE,S,SW,W,NW").split(',')
        return names[((normalize(bearing) + 22.5) / 45).toInt() % 8]
    }

    private fun normalize(deg: Double): Double = ((deg % 360) + 360) % 360
}
