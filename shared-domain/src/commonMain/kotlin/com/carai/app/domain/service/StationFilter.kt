package com.carai.app.domain.service

import com.carai.app.core.location.Geo

/** 充电站和到当前位置的直线距离 */
data class NearbyStation(val station: ChargingStation, val meters: Double)

/** 充电站的筛选与排序。[cheapest] 按价格从低到高，同价的近的在前；否则按距离 */
data class StationFilter(val fastOnly: Boolean = false, val freeOnly: Boolean = false, val cheapest: Boolean = false) {
    fun apply(stations: List<ChargingStation>, latitude: Double, longitude: Double): List<NearbyStation> {
        val near = stations.filter { (!fastOnly || it.fast) && (!freeOnly || it.freePiles > 0) }
            .map { NearbyStation(it, Geo.distanceMeters(latitude, longitude, it.latitude, it.longitude)) }.sortedBy { it.meters }
        return if (cheapest) near.sortedBy { it.station.centsPerKwh } else near
    }
}
