package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.domain.contract.CarApi
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.contract.CarGarage
import com.carai.app.domain.contract.Place
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 爱车模块对外接口的实现，数据都来自 [VehicleManager] */
class VehicleCarApi(private val vehicles: VehicleManager, private val clock: AppClock) : CarApi {
    override val garage: Flow<CarGarage> = vehicles.garage.map { it.toBrief() }.distinctUntilChanged()
    override val garageNow: CarGarage get() = vehicles.garage.value.toBrief()

    override suspend fun ensureLoaded(): AppResult<Unit> = if (vehicles.garage.value.loaded) AppResult.Success(Unit) else vehicles.refresh().map { }

    override fun destinationTarget(): CarBrief? = vehicles.garage.value.current?.takeIf { it.allows(SharePermission.CONTROL, clock.nowMillis()) && it.supports(VehicleAbility.DESTINATION) }?.toBrief()

    override suspend fun sendDestination(place: Place) = vehicles.sendDestination(place.gcj02.let { Destination(place.name, it.latitude, it.longitude) })

    private fun Vehicle.toBrief() = CarBrief(vin, name, model, plate)
    private fun GarageState.toBrief() = CarGarage(loaded, vehicles.map { it.toBrief() }, current?.toBrief())
}
