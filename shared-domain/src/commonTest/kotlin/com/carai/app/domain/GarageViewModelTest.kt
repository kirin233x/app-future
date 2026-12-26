package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.vehicle.GarageViewModel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GarageViewModelTest {
    private var offline = false
    private val engine = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = if (offline) MockHttpEngine.networkError() else engine.execute(request)
        }),
        AppConfig(useMockApi = false),
    )

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        graph.login("13812345678", MockApi.MOCK_SMS_CODE)
        block()
    }
    private fun TestScope.open() = graph.car.garageViewModel(backgroundScope)
    private val GarageViewModel.cars get() = garage.value.vehicles
    private val GarageViewModel.invites get() = state.value.invites

    @Test
    fun failsThenRetries() = test {
        offline = true
        val vm = open()
        advanceTimeBy(5_000) // 断网时会先重试几次
        assertNotNull(vm.state.value.error)
        assertFalse(vm.garage.value.loaded)
        offline = false
        vm.load()
        assertNull(vm.state.value.error)
        assertTrue(vm.cars.isNotEmpty())
        assertTrue(vm.invites.isNotEmpty())
    }

    @Test
    fun acceptedCarAppearsAndInviteGoesAway() = test {
        val vm = open()
        val invite = vm.invites.first()
        val car = vm.accept(invite).getOrNull()!!
        assertTrue(vm.cars.any { it.vin == car.vin })
        assertTrue(vm.invites.none { it.id == invite.id })
        assertNotNull(vm.accept(invite).errorOrNull(), "用过的邀请不能再用")
    }

    @Test
    fun declinedInviteGoesAway() = test {
        val vm = open()
        val invite = vm.invites.first()
        val count = vm.cars.size
        offline = true
        assertNotNull(vm.decline(invite).errorOrNull())
        assertTrue(invite in vm.invites, "没拒绝成功要留着")
        offline = false
        vm.decline(invite)
        assertTrue(vm.invites.none { it.id == invite.id })
        assertEquals(count, vm.cars.size)
    }

    @Test
    fun editsSelectsAndUnbindsTheSharedGarage() = test {
        val vm = open()
        val vin = vm.cars.last().vin
        vm.select(vin)
        assertEquals(vin, graph.vehicles.garage.value.current?.vin)
        vm.rename(vin, "周末用车")
        vm.changePlate(vin, "")
        assertEquals("周末用车" to "", vm.cars.first { it.vin == vin }.let { it.name to it.plate })
        assertIs<AppError.Validation>(vm.rename(vin, " ").errorOrNull())
        assertIs<AppError.Validation>(vm.changePlate(vin, "123").errorOrNull())
        vm.unbind(vin)
        assertTrue(graph.vehicles.garage.value.vehicles.none { it.vin == vin })
    }
}
