package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.storage.KvIds
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.CloudChannel
import com.carai.app.domain.vehicle.CommandChannel
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.domain.vehicle.CommandTicket
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.ControlRequest
import com.carai.app.domain.vehicle.RemoteVehicleRepository
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.vehicle.isCommandUnknown
import com.carai.app.domain.vehicle.notSent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 近场和云端之间怎么选、怎么换。近场是模拟的，真实蓝牙还没有接 */
class CommandChannelTest {
    private class NearChannel : CommandChannel {
        override val id = "near"
        override val requires = VehicleAbility.NEAR_CONTROL
        var connected = true
        var failure: AppError? = null
        var state = CommandState.SUCCESS
        val sent = mutableListOf<String>()
        override fun available(vin: String) = connected
        override suspend fun send(vin: String, id: String, request: ControlRequest): AppResult<CommandTicket> {
            if (failure == null || failure is AppError.Network) sent += id
            return failure?.let { AppResult.Failure(it) } ?: AppResult.Success(CommandTicket(id))
        }
        override suspend fun result(vin: String, id: String) = AppResult.Success(CommandTicket(id, state))
    }

    private val backend = FaultyBackend()
    private val near = NearChannel()
    private var online = true
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))
    private val vehicles = RemoteVehicleRepository(graph.apiClient).let { repo ->
        VehicleManager(repo, graph.sessionManager, graph.core.cache, graph.core.accounts, graph.core.kv(KvIds.SETTINGS), graph.clock, listOf(near, CloudChannel(repo) { online }))
    }

    private fun cloudSent() = backend.requests.count { it.startsWith("POST") && it.endsWith("/commands") }
    private fun test(block: suspend () -> Unit) = runTest {
        graph.sessionManager.login(Session("mock-token-u1", user = User("u1", "u1")))
        vehicles.refresh()
        block()
    }

    @Test
    fun switchesBetweenChannels() = test {
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(1 to 0, near.sent.size to cloudSent(), "在车旁边走近场")
        near.connected = false
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(1 to 1, near.sent.size to cloudSent(), "走远了走云端")
        online = false
        assertTrue("没有发出" in vehicles.control(ControlCommand.LOCK).errorOrNull()!!.userMessage)
        near.connected = true
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull(), "没有网络也能在车旁边控车")
        assertEquals(2 to 1, near.sent.size to cloudSent())
    }

    @Test
    fun unauthorizedChannelIsNeverUsed() = test {
        // 低配车没有近场授权
        vehicles.bind("LCARA100000000009")
        assertTrue(VehicleAbility.NEAR_CONTROL.id !in vehicles.garage.value.current!!.features)
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(0 to 1, near.sent.size to cloudSent())
    }

    @Test
    fun onlyUnsentCommandsMoveToTheNextChannel() = test {
        near.failure = notSent("连接断开")
        assertNotNull(vehicles.control(ControlCommand.LOCK).getOrNull())
        assertEquals(1, cloudSent())

        // 发到一半断开：车可能已经执行，不能再从云端发一次
        near.failure = AppError.Network("断开")
        near.state = CommandState.PENDING
        assertTrue(vehicles.control(ControlCommand.AC_ON).errorOrNull()!!.isCommandUnknown)
        assertEquals(1, cloudSent())
        // 换到云端后再点：先回近场通道查上一次的结果
        near.connected = false
        assertTrue(vehicles.control(ControlCommand.AC_ON).errorOrNull()!!.isCommandUnknown)
        assertEquals(1 to 1, near.sent.size to cloudSent())
        near.state = CommandState.SUCCESS
        assertNotNull(vehicles.control(ControlCommand.AC_ON).getOrNull())
        assertEquals(1 to 1, near.sent.size to cloudSent())
    }
}
