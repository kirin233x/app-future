package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.service.BookingType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BookingViewModelTest {
    private fun tomorrow(g: AppGraph) = DateTimes.today(clock = g.clock).plus(1, DateTimeUnit.DAY)

    @Test
    fun pickedCarOnlyAffectsThisBooking() = runTest(UnconfinedTestDispatcher()) {
        val g = ownerGraph()
        g.car.acceptInvite(g.car.vehicleShareRepository.invites().getOrNull()!!.first().id)
        val vm = g.service.bookingViewModel(BookingType.MAINTENANCE, backgroundScope)
        val current = g.vehicles.garage.value.current!!.vin
        assertEquals(current, vm.state.value.vehicle?.vin)
        val other = vm.state.value.garage.cars.first { it.vin != current }.vin
        vm.pickCar(other)
        assertEquals(other, vm.state.value.vehicle?.vin)
        assertEquals(current, g.vehicles.garage.value.current?.vin, "不能切换当前车")
        g.vehicles.unbind(other)
        assertEquals(current, vm.state.value.vehicle?.vin, "选的车解绑后回到当前车")
    }

    @Test
    fun loadsGarageOnlyForMaintenance() = runTest(UnconfinedTestDispatcher()) {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true)).apply { login("13812345678", "123456") }
        g.service.bookingViewModel(BookingType.TEST_DRIVE, backgroundScope)
        assertFalse(g.vehicles.garage.value.loaded)
        val vm = g.service.bookingViewModel(BookingType.MAINTENANCE, backgroundScope)
        testScheduler.advanceTimeBy(5_000)
        assertTrue(vm.state.value.garage.loaded)
        assertNotNull(vm.state.value.vehicle)
    }

    @Test
    fun changingCityClearsTheStore() = runTest(UnconfinedTestDispatcher()) {
        val g = ownerGraph()
        val vm = g.service.bookingViewModel(BookingType.TEST_DRIVE, backgroundScope)
        assertFalse(vm.state.value.edited)
        val store = vm.stores().getOrNull()!!.first()
        vm.pickStore(store)
        assertTrue(vm.state.value.edited)
        vm.pickCity(vm.state.value.city)
        assertEquals(store, vm.state.value.store, "选同一个城市不清空")
        vm.pickCity("广州市")
        assertNull(vm.state.value.store)
        assertTrue(vm.stores().getOrNull()!!.all { "广州市" in it.name })
    }

    @Test
    fun submitsOnceAndKeepsTheFormOnFailure() = runTest(UnconfinedTestDispatcher()) {
        val g = ownerGraph()
        val vm = g.service.bookingViewModel(BookingType.MAINTENANCE, backgroundScope)
        assertEquals("请选择门店", vm.submit("").errorOrNull()?.userMessage)
        assertFalse(vm.state.value.submitting)
        val store = vm.stores().getOrNull()!!.first()
        vm.pickStore(store)
        vm.pickDate(tomorrow(g))
        val first = async(start = CoroutineStart.UNDISPATCHED) { vm.submit(" 有异响 ") }
        assertTrue(vm.state.value.submitting)
        assertIs<AppError.Validation>(vm.submit("").errorOrNull(), "提交中不能再提交")
        assertEquals(store.name, first.await().getOrNull()?.storeName)
        assertFalse(vm.state.value.submitting)
    }
}
