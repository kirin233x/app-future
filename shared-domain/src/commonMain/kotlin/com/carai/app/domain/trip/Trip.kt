package com.carai.app.domain.trip

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.report.DrivingReport
import kotlinx.serialization.Serializable

/**
 * 一次行程：从挂挡出发到停车锁车。
 * @param score 驾驶评分，满分 100；太短的行程没有评分
 * @param hardAccelerations 急加速次数，[hardBrakes] 急刹车，[sharpTurns] 急转弯
 */
@Serializable
data class Trip(
    val id: String,
    val startedAtMillis: Long = 0,
    val endedAtMillis: Long = 0,
    val from: String = "",
    val to: String = "",
    val distanceKm: Double = 0.0,
    val energyKwh: Double = 0.0,
    val fromPercent: Int = 0,
    val toPercent: Int = 0,
    val maxSpeedKmh: Int = 0,
    val score: Int? = null,
    val hardAccelerations: Int = 0,
    val hardBrakes: Int = 0,
    val sharpTurns: Int = 0,
) {
    val durationMillis: Long get() = (endedAtMillis - startedAtMillis).coerceAtLeast(0)
    val averageKmh: Double get() = if (durationMillis == 0L) 0.0 else distanceKm / (durationMillis / 3_600_000.0)
    /** 百公里电耗；没开动时为 null */
    val consumption: Double? get() = DrivingReport.consumptionOf(distanceKm, energyKwh)
}

/** 行程明细。涉及去过哪里，只存服务端，不在本地缓存 */
interface TripRepository {
    /** 新的在前 */
    suspend fun trips(vin: String, cursor: String?, size: Int): AppResult<Page<Trip>>
    suspend fun trip(vin: String, id: String): AppResult<Trip>
    suspend fun delete(vin: String, id: String): AppResult<Unit>
}

class RemoteTripRepository(private val http: HttpClient) : TripRepository {
    override suspend fun trips(vin: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Trip>>>("/vehicles/$vin/trips", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun trip(vin: String, id: String) = http.get<ApiEnvelope<Trip>>("/vehicles/$vin/trips/$id").unwrap()
    override suspend fun delete(vin: String, id: String) = http.delete<ApiEnvelope<Boolean>>("/vehicles/$vin/trips/$id").unwrap().map { }
}
