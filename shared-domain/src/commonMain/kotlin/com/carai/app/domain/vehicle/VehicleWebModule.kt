package com.carai.app.domain.vehicle

import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.web.WebMethod
import com.carai.app.core.web.WebModule
import com.carai.app.core.web.WebScopes
import kotlinx.coroutines.flow.map

/** 车辆信息，只读。控车不开放给网页：需要时打开 App 的控车页 */
class VehicleWebModule(private val vehicles: VehicleManager) : WebModule {
    override val methods = listOf(
        WebMethod("vehicle.current", WebScopes.VEHICLE, "当前车辆：{name, model, plate}，车牌脱敏；没有车返回 null") {
            loaded().map { g -> g.current?.let { mapOf("name" to it.name, "model" to it.model, "plate" to Masker.plate(it.plate)) } }
        },
        WebMethod("vehicle.status", WebScopes.VEHICLE, "车况：{battery, range, odometer, charging}，不含位置") {
            loaded().flatMap { vehicles.refreshStatus() }
                .map { mapOf("battery" to it.batteryPercent, "range" to it.rangeKm, "odometer" to it.odometerKm, "charging" to it.charging) }
        },
    )

    private suspend fun loaded() = if (vehicles.garage.value.loaded) AppResult.Success(vehicles.garage.value) else vehicles.refresh()
}
