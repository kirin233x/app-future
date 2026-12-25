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

/** 对助手说的找充电站条件：「附近有空位的快充」「最便宜的充电站」 */
enum class StationWish(val id: String, private val words: Regex) {
    FAST("fast", Regex("快充|超充")),
    FREE("free", Regex("空位|空闲|空桩|有位|不用排队|不排队")),
    CHEAPEST("cheapest", Regex("便宜|价格低|价格最低|省钱"));

    companion object {
        fun find(sentence: String): String? = entries.filter { it.words.containsMatchIn(sentence) }.joinToString(",") { it.id }.ifEmpty { null }

        fun idsOf(f: StationFilter): String = listOfNotNull(FAST.takeIf { f.fastOnly }, FREE.takeIf { f.freeOnly }, CHEAPEST.takeIf { f.cheapest }).joinToString(",") { it.id }

        /** 认不出的取值忽略：可能来自云端或外部链接 */
        fun parse(ids: String?): StationFilter {
            val said = ids.orEmpty().split(',').map { it.trim() }
            return StationFilter(fastOnly = FAST.id in said, freeOnly = FREE.id in said, cheapest = CHEAPEST.id in said)
        }
    }
}
