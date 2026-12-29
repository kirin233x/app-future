package com.carai.app.domain.vehicle

import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.web.WebMethod
import com.carai.app.core.web.WebModule
import com.carai.app.core.web.WebScopes
import kotlinx.coroutines.flow.map

/** 车辆信息，只读。控车不开放给网页：需要时打开 App 的爱车页 */
class VehicleWebModule(private val vehicles: VehicleManager) : WebModule {
    override val methods = listOf(
        WebMethod("vehicle.current", WebScopes.VEHICLE, "当前车辆：{name, model, plate}，车牌脱敏；没有车返回 null") {
            loaded().map { g -> g.current?.let { mapOf("name" to it.name, "model" to it.model, "plate" to Masker.plate(it.plate)) } }
        },
        WebMethod("vehicle.status", WebScopes.VEHICLE, "车况：{battery, range, odometer, charging, reportedAt}，不含位置；没有上报的是 null，reportedAt 是电量的上报时间") {
            loaded().flatMap { vehicles.refreshStatus() }
                .map { s ->
                    val energy = s.reportedAt(StatusPart.ENERGY)
                    mapOf(
                        "battery" to s.batteryPercent.takeIf { energy != null }, "range" to s.rangeKm.takeIf { energy != null },
                        "odometer" to s.odometerKm.takeIf { s.reportedAt(StatusPart.MILEAGE) != null },
                        "charging" to s.charging.takeIf { energy != null }, "reportedAt" to energy,
                    )
                }
        },
    )

    private suspend fun loaded() = if (vehicles.garage.value.loaded) AppResult.Success(vehicles.garage.value) else vehicles.refresh()
}
