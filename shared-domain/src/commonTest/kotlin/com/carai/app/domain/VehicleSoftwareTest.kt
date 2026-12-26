package com.carai.app.domain

import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.ota.SoftwareUpdate
import com.carai.app.domain.ota.UpdateState
import com.carai.app.domain.sentry.SentryEventType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 车辆系统升级、哨兵事件 */
class VehicleSoftwareTest {
    @Test
    fun downloadScheduleAndInstall() = runTest {
        val g = ownerGraph()
        val repo = g.car.vehicleSoftwareRepository
        val vin = g.vehicles.currentOwned().getOrNull()!!.vin
        val start = repo.software(vin).getOrNull()!!
        val version = start.update!!.version
        assertTrue(repo.install(vin, version, 0).errorOrNull() != null, "没下载不能安装")

        suspend fun waitWhile(s: UpdateState) { repeat(10) { if (repo.software(vin).getOrNull()!!.update?.state != s) return } }
        assertEquals(UpdateState.DOWNLOADING, repo.download(vin, version).getOrNull()!!.update!!.state)
        waitWhile(UpdateState.DOWNLOADING)
        val now = g.clock.nowMillis()
        assertIs<AppError.Validation>(repo.install(vin, version, now - 1).errorOrNull())
        val scheduled = repo.install(vin, version, now + 60_000).getOrNull()!!.update!!
        assertEquals(UpdateState.SCHEDULED to now + 60_000, scheduled.state to scheduled.scheduledAtMillis)
        assertEquals(UpdateState.READY, repo.cancelSchedule(vin).getOrNull()!!.update!!.state)

        repo.install(vin, version, 0)
        waitWhile(UpdateState.INSTALLING)
        val done = repo.software(vin).getOrNull()!!
        assertEquals(version, done.version)
        assertNull(done.update)
        assertTrue(repo.setAutoInstall(vin, true).getOrNull()!!.autoInstall)
    }

    @Test
    fun borrowedVehicleCannotBeUpgraded() = runTest {
        val g = ownerGraph()
        val car = g.car.acceptInvite(g.car.vehicleShareRepository.invites().getOrNull()!!.first().id).getOrNull()!!
        g.vehicles.select(car.vin)
        assertIs<AppError.Validation>(g.vehicles.currentOwned().errorOrNull())
    }

    /** 新状态不能被当成可以安装 */
    @Test
    fun unknownValuesFallBackSafely() {
        assertEquals(UpdateState.AVAILABLE, AppJson.decodeFromString<SoftwareUpdate>("""{"version":"9","state":"verifying"}""").state)
        assertEquals(SentryEventType.OTHER, SentryEventType.of("drone_nearby"))
    }

    @Test
    fun openingSentryEventMarksItRead() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        suspend fun first() = g.car.sentryRepository.events(vin, null, 20).getOrNull()!!.items.first()
        val event = first()
        assertFalse(event.read)
        g.car.sentryRepository.event(vin, event.id)
        assertTrue(first().read)
        g.car.sentryRepository.delete(vin, event.id)
        assertTrue(first().id != event.id)
        assertTrue(g.car.sentryRepository.event(vin, event.id).errorOrNull() != null)
    }
}
