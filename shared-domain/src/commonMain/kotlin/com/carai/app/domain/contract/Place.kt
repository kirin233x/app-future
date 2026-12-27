package com.carai.app.domain.contract

import com.carai.app.core.location.CoordType
import com.carai.app.core.location.CoordinateConverter
import com.carai.app.core.location.Location

/** 位置是谁给的。来源不同，能相信到什么程度也不同 */
enum class PlaceSource {
    /** 手机定位，用户此刻的位置 */
    PHONE,
    /** 车辆上报的停放位置，可能是几小时前的 */
    VEHICLE,
    STATION,
    STORE,
    /** 用户搜索后选的 */
    SEARCH,
    /** 定位不了时的默认位置，**不是用户的位置**，界面上要说明 */
    DEFAULT,
}

/**
 * 一个地点。手机、车辆、充电站、门店和搜索结果都用它，导航、发送到车、算距离只认它，不直接传经纬度。
 * 坐标系、精度（米，未知为 -1）、是什么时候的位置都在 [location] 里，用坐标前先取 [gcj02]。
 */
data class Place(val name: String, val address: String, val source: PlaceSource, val location: Location) {
    /** 国内地图和我们的接口都用这个坐标系 */
    val gcj02: Location get() = CoordinateConverter.convert(location, CoordType.GCJ02)

    fun metersTo(other: Place): Double {
        val (a, b) = gcj02 to other.gcj02
        return CoordinateConverter.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
    }

    companion object {
        /** 接口里的坐标都是 GCJ-02。坐标不合法、或者是没赋值的 (0, 0) 时返回 null，不能拿去导航 */
        fun fromApi(name: String, address: String, source: PlaceSource, latitude: Double?, longitude: Double?, accuracyMeters: Double = -1.0, atMillis: Long = 0): Place? {
            if (latitude == null || longitude == null || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            if (latitude == 0.0 && longitude == 0.0) return null
            return Place(name, address, source, Location(latitude, longitude, accuracyMeters, timeMillis = atMillis, coordType = CoordType.GCJ02))
        }
    }
}
