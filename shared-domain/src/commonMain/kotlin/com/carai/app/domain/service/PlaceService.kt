package com.carai.app.domain.service

import com.carai.app.core.i18n.i18n
import com.carai.app.core.location.CoordType
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationService
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource

/** 找附近的东西时「附近」指哪里 */
class PlaceService(private val location: LocationService, private val clock: AppClock) {
    /** 刚定位过的手机位置，不会重新定位；太久以前的不算，人可能已经走远了 */
    fun recent(): Place? = location.lastLocation?.takeIf { clock.nowMillis() - it.timeMillis in 0..RECENT_MS }?.let(::phone)

    /** 定位手机，会申请权限 */
    suspend fun locate(timeoutMs: Long = LocationOptions().timeoutMs): AppResult<Place> = location.current(LocationOptions(timeoutMs = timeoutMs)).map(::phone)

    /** 定位不了、用户也没选地点时用它，附近的结果只能当作示例 */
    val default: Place get() = Place(i18n("service_default_place"), "", PlaceSource.DEFAULT, Location(22.5405, 113.9345, coordType = CoordType.GCJ02))

    private fun phone(l: Location) = Place(i18n("service_current_place"), "", PlaceSource.PHONE, l)

    private companion object {
        const val RECENT_MS = 5 * 60_000L
    }
}
