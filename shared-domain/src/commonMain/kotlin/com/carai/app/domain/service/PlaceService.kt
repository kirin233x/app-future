package com.carai.app.domain.service

import com.carai.app.core.i18n.i18n
import com.carai.app.core.location.CoordType
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationService
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource
import kotlinx.serialization.Serializable

/** 接口返回的搜索结果，坐标是 GCJ-02 */
@Serializable
data class FoundPlace(val name: String, val address: String = "", val latitude: Double? = null, val longitude: Double? = null)

/** 地点搜索和地址解析，由服务端调用地图服务商，App 里不放地图的密钥 */
interface PlaceRepository {
    /** [keyword] 可以是名称，也可以是一整段地址；[latitude] [longitude] 传了就近的在前 */
    suspend fun search(keyword: String, latitude: Double?, longitude: Double?): AppResult<List<FoundPlace>>
}

class RemotePlaceRepository(private val http: HttpClient) : PlaceRepository {
    override suspend fun search(keyword: String, latitude: Double?, longitude: Double?) =
        http.get<ApiEnvelope<List<FoundPlace>>>("/places", mapOf("keyword" to keyword, "lat" to latitude, "lng" to longitude)).unwrap()
}

/** 地点从哪来：手机定位、搜索、默认位置 */
class PlaceService(private val location: LocationService, private val repo: PlaceRepository, private val clock: AppClock) {
    /** 刚定位过的手机位置，不会重新定位；太久以前的不算，人可能已经走远了 */
    fun recent(): Place? = location.lastLocation?.takeIf { clock.nowMillis() - it.timeMillis in 0..RECENT_MS }?.let(::phone)

    /** 定位手机，会申请权限 */
    suspend fun locate(timeoutMs: Long = LocationOptions().timeoutMs): AppResult<Place> = location.current(LocationOptions(timeoutMs = timeoutMs)).map(::phone)

    /** 搜名称或地址。没有坐标的结果去掉：选了也不能导航 */
    suspend fun search(keyword: String, near: Place?): AppResult<List<Place>> = near?.gcj02.let { here ->
        repo.search(keyword.trim().take(MAX_KEYWORD), here?.latitude, here?.longitude)
            .map { list -> list.mapNotNull { Place.fromApi(it.name, it.address, PlaceSource.SEARCH, it.latitude, it.longitude) } }
    }

    /** 定位不了、用户也没选地点时用它，附近的结果只能当作示例 */
    val default: Place get() = Place(i18n("service_default_place"), "", PlaceSource.DEFAULT, Location(22.5405, 113.9345, coordType = CoordType.GCJ02))

    private fun phone(l: Location) = Place(i18n("service_current_place"), "", PlaceSource.PHONE, l)

    private companion object {
        const val RECENT_MS = 5 * 60_000L
        const val MAX_KEYWORD = 100
    }
}
