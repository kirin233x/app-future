package com.carai.app.domain.service

import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.CarApi
import kotlinx.coroutines.CoroutineScope

/** 服务：门店、充电站、预约 */
class ServiceGraph(private val ctx: ModuleContext, private val carApi: CarApi) : ModuleGraph() {
    private val core = ctx.core

    internal val placeRepository: PlaceRepository by lazy { RemotePlaceRepository(ctx.apiClient) }
    val serviceRepository: ServiceRepository by lazy { RemoteServiceRepository(ctx.apiClient) }

    /** 「附近」指哪里：手机位置、搜索到的地点、默认位置 */
    val places by lazy { PlaceService(core.location, placeRepository, core.clock) }

    val storeTime by lazy { StoreTime(core.serverClock) }

    val createBooking get() = CreateBookingUseCase(serviceRepository, storeTime)
    val rescheduleBooking get() = RescheduleBookingUseCase(serviceRepository, storeTime)

    fun bookingViewModel(type: BookingType, scope: CoroutineScope) = BookingViewModel(type, scope, serviceRepository, carApi, createBooking)

    override val skills get() = listOf(ServiceSkill(serviceRepository, places, core.system))
}
