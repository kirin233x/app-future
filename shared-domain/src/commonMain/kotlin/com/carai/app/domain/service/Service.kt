package com.carai.app.domain.service

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 服务宫格的一项，由服务端下发：入口增减、排序、灰度不用发版。
 * [link] 为路由链接（`carai://booking?type=maintenance`），登录 / 绑车等校验由目标页的 RouteMeta 决定；为空表示未上线。
 */
@Serializable
data class ServiceEntry(val key: String, val title: String, val icon: String = "", val badge: String? = null, val link: String = "")

@Serializable
data class ServiceGroup(val title: String, val entries: List<ServiceEntry>)

@Serializable
data class ServiceHome(val notice: String = "", val groups: List<ServiceGroup> = emptyList(), val hotline: String = "")

@Serializable
data class ChargingStation(
    val id: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val freePiles: Int,
    val totalPiles: Int,
    val centsPerKwh: Long,
    val fast: Boolean = true,
)

@Serializable
data class Store(val id: String, val name: String, val address: String, val phone: String = "")

@Serializable
enum class BookingType(val id: String, val title: String) {
    @SerialName("maintenance") MAINTENANCE("maintenance", "维保预约"),
    @SerialName("test_drive") TEST_DRIVE("test_drive", "预约试驾");

    companion object {
        fun of(id: String?): BookingType = entries.firstOrNull { it.id == id } ?: MAINTENANCE
    }
}

/** [date] 格式 yyyy-MM-dd */
@Serializable
data class BookingRequest(val type: BookingType, val storeId: String, val date: String, val vin: String? = null, val remark: String = "")

@Serializable
data class Booking(val id: String, val type: BookingType, val storeName: String, val date: String, val status: String)

interface ServiceRepository {
    suspend fun home(): AppResult<ServiceHome>
    suspend fun chargingStations(latitude: Double, longitude: Double): AppResult<List<ChargingStation>>
    suspend fun stores(city: String): AppResult<List<Store>>
    suspend fun createBooking(request: BookingRequest): AppResult<Booking>
}

class RemoteServiceRepository(private val http: HttpClient) : ServiceRepository {
    override suspend fun home() = http.get<ApiEnvelope<ServiceHome>>("/service/home").unwrap()
    override suspend fun chargingStations(latitude: Double, longitude: Double) =
        http.get<ApiEnvelope<List<ChargingStation>>>("/charging-stations", mapOf("lat" to latitude, "lng" to longitude)).unwrap()
    override suspend fun stores(city: String) = http.get<ApiEnvelope<List<Store>>>("/stores", mapOf("city" to city)).unwrap()
    override suspend fun createBooking(request: BookingRequest) = http.post<ApiEnvelope<Booking>>("/bookings", jsonBody(request)).unwrap()
}

/** 提交预约：校验门店、日期（最早明天）；维保必须带车辆 */
class CreateBookingUseCase(private val repo: ServiceRepository, private val clock: AppClock) {
    suspend operator fun invoke(type: BookingType, store: Store?, date: LocalDate?, vin: String?, remark: String = ""): AppResult<Booking> {
        val error = when {
            store == null -> "请选择门店"
            date == null -> "请选择日期"
            date <= DateTimes.today(clock = clock) -> "最早可预约明天"
            type == BookingType.MAINTENANCE && vin == null -> "请先绑定车辆"
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return repo.createBooking(BookingRequest(type, store!!.id, DateTimes.format(date!!), vin.takeIf { type == BookingType.MAINTENANCE }, remark.trim()))
    }
}
