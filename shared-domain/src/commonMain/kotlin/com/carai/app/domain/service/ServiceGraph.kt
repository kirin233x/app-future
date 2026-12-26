package com.carai.app.domain.service

import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph

/** 服务：门店、充电站、预约 */
class ServiceGraph(private val ctx: ModuleContext) : ModuleGraph() {
    private val core = ctx.core

    val serviceRepository: ServiceRepository by lazy { RemoteServiceRepository(ctx.apiClient) }

    val createBooking get() = CreateBookingUseCase(serviceRepository, core.clock)
    val rescheduleBooking get() = RescheduleBookingUseCase(serviceRepository, core.clock)

    override val skills get() = listOf(ServiceSkill(serviceRepository, core.location, core.system))
}
