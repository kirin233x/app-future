package com.carai.app.domain

import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.ShareRequest
import com.carai.app.domain.vehicle.ShareState
import com.carai.app.domain.vehicle.allows
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VehicleShareTest {
    private val request = ShareRequest(" 小李 ", "13800000001", listOf(SharePermission.CONTROL.id))

    private suspend fun AppGraph.share(vin: String, id: String, request: ShareRequest) =
        car.shares.order(vin, id, request).flatMap { o -> approver.approve(o, "").flatMap { car.shares.save(o, it) } }

    @Test
    fun ownerInvitesChangesAndRevokes() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        suspend fun list() = g.car.shares.list(vin).getOrNull()!!
        val before = list().size
        val share = g.share(vin, "", request).getOrNull()!!
        assertEquals("小李", share.name)
        assertEquals(ShareState.PENDING, share.state)
        assertFalse("13800000001" in share.phone, "手机号要脱敏")
        assertTrue(g.share(vin, "", request).errorOrNull() != null, "同一个人不能重复邀请")

        // 修改时不需要手机号
        val until = g.clock.nowMillis() + 1_000
        val changed = g.share(vin, share.id, ShareRequest("", "", emptyList(), until)).getOrNull()!!
        assertEquals(emptyList<String>() to until, changed.permissions to changed.untilMillis)

        g.car.shares.revoke(vin, share.id)
        assertEquals(before, list().size)
    }

    @Test
    fun invalidRequestsAreNotSent() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        listOf(
            request.copy(name = " "), request.copy(phone = "123"), request.copy(phone = g.sessionManager.current!!.user.phone),
            request.copy(untilMillis = g.clock.nowMillis() - 1),
        ).forEach { assertIs<AppError.Validation>(g.share(vin, "", it).errorOrNull(), "$it") }
    }

    /** 被授权的车只能做车主允许的事 */
    @Test
    fun borrowedVehicleIsLimitedToGrantedPermissions() = runTest {
        val g = ownerGraph()
        val invite = g.car.vehicleShareRepository.invites().getOrNull()!!.single()
        val car = g.car.acceptInvite(invite.id).getOrNull()!!
        assertTrue(car.borrowed)
        assertTrue(g.car.vehicleShareRepository.invites().getOrNull()!!.isEmpty())
        assertTrue(g.vehicles.garage.value.vehicles.any { it.vin == car.vin }, "接受后马上能在车库里看到")
        assertTrue(g.car.acceptInvite(invite.id).errorOrNull() != null, "用过的邀请不能再用")

        g.vehicles.select(car.vin)
        assertTrue(car.allows(SharePermission.CONTROL, g.clock.nowMillis()))
        assertTrue(g.vehicles.control(ControlCommand.LOCK).getOrNull() != null)
        assertFalse(car.allows(SharePermission.CHARGE, g.clock.nowMillis()))
        assertIs<AppError.Validation>(g.vehicles.chargeSettings().errorOrNull())
        assertIs<AppError.Validation>(g.vehicles.commandRecords(null, 20).errorOrNull())
    }

    @Test
    fun ownVehicleAllowsEverything() = runTest {
        val car = ownerGraph().vehicles.garage.value.current!!
        assertTrue(SharePermission.entries.all { car.allows(it, Long.MAX_VALUE) })
    }
}
