package com.carai.app.domain.service

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.domain.contract.CarApi
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.contract.CarGarage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** [pickedVin] 为 null 表示用当前车；只影响这次预约，不切换当前车 */
data class BookingState(
    val garage: CarGarage = CarGarage(),
    val pickedVin: String? = null,
    val city: String = "深圳市",
    val store: Store? = null,
    val date: LocalDate? = null,
    val submitting: Boolean = false,
) {
    val vehicle: CarBrief? get() = garage.cars.firstOrNull { it.vin == pickedVin } ?: garage.current

    /** 选过内容，离开前要确认 */
    val edited: Boolean get() = store != null || date != null
}

/** 新建预约（维保 / 试驾）。备注是输入框里的字，由页面保存，提交时传进来 */
class BookingViewModel(
    val type: BookingType,
    private val scope: CoroutineScope,
    private val repo: ServiceRepository,
    private val carApi: CarApi,
    private val createBooking: CreateBookingUseCase,
) {
    private val _state = MutableStateFlow(BookingState(garage = carApi.garageNow))
    val state: StateFlow<BookingState> = _state.asStateFlow()

    init {
        scope.launch { carApi.garage.collect { g -> _state.update { it.copy(garage = g) } } }
        if (type == BookingType.MAINTENANCE) scope.launch { carApi.ensureLoaded() }
    }

    fun pickCar(vin: String) = _state.update { it.copy(pickedVin = vin) }

    /** 换了城市，原来选的门店就不能用了 */
    fun pickCity(city: String) = _state.update { if (it.city == city) it else it.copy(city = city, store = null) }

    fun pickStore(store: Store) = _state.update { it.copy(store = store) }

    fun pickDate(date: LocalDate) = _state.update { it.copy(date = date) }

    /** 所选城市的门店 */
    suspend fun stores(): AppResult<List<Store>> = repo.stores(_state.value.city)

    /** [modelId] 是想试驾的车型 */
    suspend fun submit(remark: String, modelId: String? = null): AppResult<Booking> {
        val s = _state.value
        if (s.submitting) return AppResult.Failure(AppError.Validation(i18n("common_submitting")))
        _state.update { it.copy(submitting = true) }
        try {
            return createBooking(type, s.store, s.date, s.vehicle?.vin, remark, modelId)
        } finally {
            _state.update { it.copy(submitting = false) }
        }
    }
}
