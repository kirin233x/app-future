package com.carai.app.domain.service

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 服务宫格的一项，由服务端下发：入口增减、排序、灰度不用发版。
 * [link] 为路由链接（`carai://booking?type=maintenance`），登录 / 绑车等校验由目标页的 RouteMeta 决定；为空表示未上线。
 */
@Serializable
data class ServiceEntry(val key: String, val title: String, val icon: String = "", val badge: String? = null, val link: String = "")

@Serializable
data class ServiceGroup(val title: String, val entries: List<ServiceEntry>)

/** @param floor 运营楼层，用 `OpsCard.parse` 检查后才能显示；写成什么样都不影响其他内容 */
@Serializable
data class ServiceHome(val notice: String = "", val groups: List<ServiceGroup> = emptyList(), val hotline: String = "", val floor: JsonElement? = null)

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
) {
    /** 坐标有问题时为 null，不能导航 */
    val place: Place? get() = Place.fromApi(name, address, PlaceSource.STATION, latitude, longitude)
}

@Serializable
data class Store(val id: String, val name: String, val address: String, val phone: String = "", val latitude: Double? = null, val longitude: Double? = null) {
    val place: Place? get() = Place.fromApi(name, address, PlaceSource.STORE, latitude, longitude)
}

@Serializable
enum class BookingType(val id: String, internal val textId: String) {
    @SerialName("maintenance") MAINTENANCE("maintenance", textId = "booking_type_maintenance"),
    @SerialName("test_drive") TEST_DRIVE("test_drive", textId = "booking_type_test_drive");

    val title: String get() = i18n(textId)


    companion object {
        fun of(id: String?): BookingType = entries.firstOrNull { it.id == id } ?: MAINTENANCE
    }
}

/** [date] 格式 yyyy-MM-dd */
@Serializable
data class BookingRequest(val type: BookingType, val storeId: String, val date: String, val vin: String? = null, val remark: String = "")

/** [status] 直接显示；能不能改期、取消由服务端的 [cancellable] 决定（临近到店、已完成的不能） */
@Serializable
data class Booking(
    val id: String, val type: BookingType, val storeName: String, val date: String, val status: String,
    val storePhone: String = "", val cancellable: Boolean = false,
)

interface ServiceRepository {
    suspend fun home(): AppResult<ServiceHome>
    suspend fun chargingStations(latitude: Double, longitude: Double): AppResult<List<ChargingStation>>
    suspend fun stores(city: String): AppResult<List<Store>>
    suspend fun createBooking(request: BookingRequest): AppResult<Booking>
    /** 我的预约，新的在前 */
    suspend fun bookings(cursor: String?, size: Int): AppResult<Page<Booking>>
    suspend fun cancelBooking(id: String): AppResult<Booking>
    /** 改到 [date]（yyyy-MM-dd），门店要重新确认。页面用 [RescheduleBookingUseCase] */
    suspend fun rescheduleBooking(id: String, date: String): AppResult<Booking>
}

class RemoteServiceRepository(private val http: HttpClient) : ServiceRepository {
    override suspend fun home() = http.get<ApiEnvelope<ServiceHome>>("/service/home").unwrap()
    override suspend fun chargingStations(latitude: Double, longitude: Double) =
        http.get<ApiEnvelope<List<ChargingStation>>>("/charging-stations", mapOf("lat" to latitude, "lng" to longitude)).unwrap()
    override suspend fun stores(city: String) = http.get<ApiEnvelope<List<Store>>>("/stores", mapOf("city" to city)).unwrap()
    override suspend fun createBooking(request: BookingRequest) = http.post<ApiEnvelope<Booking>>("/bookings", jsonBody(request)).unwrap()
    override suspend fun bookings(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Booking>>>("/bookings", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun cancelBooking(id: String) = http.post<ApiEnvelope<Booking>>("/bookings/$id/cancel").unwrap()
    override suspend fun rescheduleBooking(id: String, date: String) = http.put<ApiEnvelope<Booking>>("/bookings/$id", jsonBody(BookingDate(date))).unwrap()
}

@Serializable
internal data class BookingDate(val date: String)

private fun tooEarly(date: LocalDate, clock: AppClock) = date <= DateTimes.today(clock = clock)
private val TOO_EARLY get() = i18n("service_too_early")

/** 预约改期：最早明天；日期没变就不发请求 */
class RescheduleBookingUseCase(private val repo: ServiceRepository, private val clock: AppClock) {
    suspend operator fun invoke(booking: Booking, date: LocalDate): AppResult<Booking> {
        if (tooEarly(date, clock)) return AppResult.Failure(AppError.Validation(TOO_EARLY))
        val text = DateTimes.format(date)
        return if (text == booking.date) AppResult.Success(booking) else repo.rescheduleBooking(booking.id, text)
    }
}

/** 提交预约：校验门店、日期（最早明天）；维保必须带车辆 */
class CreateBookingUseCase(private val repo: ServiceRepository, private val clock: AppClock) {
    suspend operator fun invoke(type: BookingType, store: Store?, date: LocalDate?, vin: String?, remark: String = ""): AppResult<Booking> {
        val error = when {
            store == null -> i18n("service_choose_store")
            date == null -> i18n("service_choose_date")
            tooEarly(date, clock) -> TOO_EARLY
            type == BookingType.MAINTENANCE && vin == null -> i18n("common_no_vehicle")
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return repo.createBooking(BookingRequest(type, store!!.id, DateTimes.format(date!!), vin.takeIf { type == BookingType.MAINTENANCE }, remark.trim()))
    }
}
