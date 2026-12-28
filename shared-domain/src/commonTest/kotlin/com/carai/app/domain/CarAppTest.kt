package com.carai.app.domain

import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.AccountStores
import com.carai.app.domain.service.StationFilter
import com.carai.app.domain.service.StationWish
import com.carai.app.domain.service.ChargingStation
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.domain.vehicle.CommandRecord
import com.carai.app.core.json.AppJson
import com.carai.app.core.location.FakeLocationProvider
import com.carai.app.domain.assistant.understand.LocalPlan
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.carai.app.core.CoreGraph
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.DateTimes
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.service.BookingType
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.of
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.carai.app.domain.vehicle.ChargeSettings
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationException
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationProvider
import com.carai.app.domain.assistant.FunctionRisk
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

class CarAppTest {
    private val nav = RecordingNavigator()
    private val tracker = MemoryTrackerProvider()

    private fun graph() = AppGraph(CoreGraph.forTest(navigator = nav, trackerProvider = tracker), AppConfig(useMockApi = true)).apply {
        core.router.register(
            RouteMeta("agreement", skipGlobalRequirements = true),
            RouteMeta("control", requires = setOf(AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)),
        )
        onAppStart(GuardPages("login", "agreement", "bind"))
    }

    private suspend fun AppGraph.signIn(phone: String = "13812345678") = login(phone, MockApi.MOCK_SMS_CODE)

    private fun AppGraph.finishCurrent() {
        val p = nav.opened.last().params
        core.router.finishAndResume { p[it]?.toString() }
    }

    @Test
    fun controlPageGuidesThroughPrivacyLoginAgreementAndVehicle() = runTest {
        val g = graph()
        g.core.router.openUrl("carai://control?tab=ac")
        assertEquals("agreement" to "privacy", nav.opened.last().let { it.page to it.params["id"] })
        g.agreements.accept(Agreements.PRIVACY); g.finishCurrent()
        assertEquals("login", nav.opened.last().page)
        g.signIn(); g.finishCurrent()
        assertEquals("agreement" to "car_control", nav.opened.last().let { it.page to it.params["id"] })
        // 已加载但没有车 → 绑车页
        g.vehicles.refresh()
        g.vehicles.garage.value.vehicles.forEach { g.vehicles.unbind(it.vin) }
        g.agreements.accept(Agreements.CAR_CONTROL); g.finishCurrent()
        assertEquals("bind", nav.opened.last().page)
        assertNotNull(g.vehicles.bind("lcara100000000009").getOrNull()); g.finishCurrent()
        assertEquals("control" to "ac", nav.opened.last().let { it.page to it.params["tab"] })
    }

    @Test
    fun noTrackingBeforePrivacyAccepted() {
        val g = graph()
        g.core.tracker.click("before")
        assertTrue(tracker.events.isEmpty())
        assertTrue(tracker.commonParams.isEmpty())
        g.agreements.accept(Agreements.PRIVACY)
        g.core.tracker.click("after")
        assertEquals(listOf("after"), tracker.events.map { it.name })
        assertTrue("platform" in tracker.commonParams)
        g.agreements.revoke(Agreements.PRIVACY)
        g.core.tracker.click("revoked")
        assertEquals(1, tracker.events.size)
    }

    @Test
    fun agreementsArePerUserAndVersioned() {
        val kv = InMemoryKeyValueStore()
        var uid: String? = null
        val accounts = AccountStores(InMemoryKeyValueStoreFactory()::open) { uid }
        val m = AgreementManager(kv, accounts)
        assertFalse(m.accept(Agreements.CAR_CONTROL))
        uid = "a"
        assertTrue(m.accept(Agreements.CAR_CONTROL))
        uid = "b"
        assertFalse(m.isAccepted(Agreements.CAR_CONTROL))
        uid = "a"
        assertTrue(AgreementManager(kv, accounts).isAccepted(Agreements.CAR_CONTROL))
        assertFalse(m.isAccepted(Agreements.CAR_CONTROL.copy(version = 2)))
        m.revoke(Agreements.CAR_CONTROL)
        assertFalse(m.isAccepted(Agreements.CAR_CONTROL))
    }

    @Test
    fun vehicleControlUpdatesStatusAndResetsOnLogout() = runTest {
        val g = graph()
        g.signIn()
        assertIs<AppError.Validation>(g.vehicles.control(ControlCommand.UNLOCK).errorOrNull())
        g.vehicles.refresh()
        assertTrue(g.vehicles.refreshStatus().getOrNull()!!.locked)
        val first = async(start = CoroutineStart.UNDISPATCHED) { g.control(ControlCommand.UNLOCK) }
        assertEquals(setOf(ControlCommand.UNLOCK), g.vehicles.running.value.of(g.vehicles.garage.value.current!!.vin))
        assertIs<AppError.Validation>(g.control(ControlCommand.UNLOCK).errorOrNull())
        assertFalse(first.await().getOrNull()!!.locked)
        assertFalse(g.vehicles.status.value!!.locked)
        assertTrue(g.vehicles.running.value.isEmpty())

        assertIs<AppError.Validation>(g.vehicles.bind("123").errorOrNull())
        g.logout()
        assertNull(g.vehicles.status.value)
        assertFalse(g.vehicles.garage.value.loaded)
        assertTrue(g.core.kv(com.carai.app.core.storage.KvIds.CACHE).keys().none { "vehicle:" in it })
    }

    @Test
    fun staleVehicleListFromPreviousAccountIsDropped() = runTest {
        val g = graph()
        g.signIn()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { g.vehicles.refresh() }
        g.logout()
        pending.await()
        assertFalse(g.vehicles.garage.value.loaded)
    }

    @Test
    fun feedPagingAndLikeEvent() = runTest {
        val g = graph()
        val p1 = g.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 20).getOrNull()!!
        assertEquals(20, p1.items.size)
        val last = g.community.communityRepository.feed(FeedChannel.RECOMMEND, "40", 20).getOrNull()!!
        assertEquals(5, last.items.size)
        assertNull(last.nextKey)
        assertNotNull(g.community.toggleLike(p1.items[0]).errorOrNull(), "未登录不能点赞")
        g.signIn()
        val events = mutableListOf<PostChanged>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { g.core.events.events<PostChanged>().collect { events += it } }
        val liked = g.community.toggleLike(p1.items[1]).getOrNull()!!
        assertTrue(liked.liked)
        assertEquals(p1.items[1].likes + 1, liked.likes)
        testScheduler.advanceUntilIdle()
        assertEquals(liked, events.single().post)
        job.cancel()
    }

    @Test
    fun bookingCanBeCancelledOnce() = runTest {
        val g = graph()
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val store = g.service.serviceRepository.stores("深圳市").getOrNull()!!.first()
        val date = DateTimes.today(clock = g.clock).plus(2, DateTimeUnit.DAY)
        val b = g.service.createBooking(BookingType.TEST_DRIVE, store, date, null).getOrNull()!!
        suspend fun first() = g.service.serviceRepository.bookings(null, 20).getOrNull()!!.items.first()
        assertEquals(b, first())
        assertTrue(b.cancellable)
        assertEquals(false, g.service.serviceRepository.cancelBooking(b.id).getOrNull()!!.cancellable)
        assertEquals("已取消", first().status)
        assertIs<AppError.Business>(g.service.serviceRepository.cancelBooking(b.id).errorOrNull())
    }

    @Test
    fun favoriteProductsNewestFirst() = runTest {
        val g = graph()
        suspend fun product(id: String) = g.mall.mallRepository.product(id).getOrNull()!!
        suspend fun mine() = g.mall.mallRepository.favorites(null, 20).getOrNull()!!.items.map { it.id }
        assertIs<AppError.Unauthorized>(g.mall.toggleProductFavorite(product("p1")).errorOrNull())
        g.signIn()
        g.mall.toggleProductFavorite(product("p1"))
        g.mall.toggleProductFavorite(product("p2"))
        assertEquals(listOf("p2", "p1"), mine())
        assertTrue(product("p1").favorited)
        g.mall.toggleProductFavorite(product("p1"))
        assertEquals(listOf("p2"), mine())
    }

    @Test
    fun vehicleCanBeRenamed() = runTest {
        val g = graph()
        g.signIn()
        g.vehicles.refresh()
        val vin = g.vehicles.garage.value.current!!.vin
        assertIs<AppError.Validation>(g.vehicles.update(vin, name = " ").errorOrNull())
        assertIs<AppError.Validation>(g.vehicles.update(vin, plate = "12345").errorOrNull())
        val plate = g.vehicles.garage.value.current!!.plate
        g.vehicles.update(vin, name = " 小白 ")
        assertEquals("小白" to plate, g.vehicles.garage.value.current!!.let { it.name to it.plate })
        g.vehicles.update(vin, plate = "")
        assertEquals("小白" to "", g.vehicles.garage.value.current!!.let { it.name to it.plate })
        assertIs<AppError.Business>(g.vehicles.update("LCARA100000000008", name = "x").errorOrNull())
    }

    @Test
    fun controlLeavesRecord() = runTest {
        val g = graph()
        // 车库加载失败时给出真实原因，不能说成「没有车」
        val notSignedIn = g.vehicles.commandRecords(null, 20).errorOrNull()
        assertTrue(notSignedIn != null && notSignedIn !is AppError.Validation)
        g.signIn()
        val before = g.vehicles.commandRecords(null, 20).getOrNull()!!.items
        assertTrue(before.any { it.state == CommandState.FAILED && it.message.isNotEmpty() })
        g.vehicles.control(ControlCommand.FIND)
        val after = g.vehicles.commandRecords(null, 20).getOrNull()!!.items
        assertEquals(before.size + 1, after.size)
        assertEquals(ControlCommand.FIND to CommandState.SUCCESS, after.first().let { it.command to it.state })
        // 旧版本收到新指令时不影响整页解析
        assertEquals(null, AppJson.decodeFromString<CommandRecord>("""{"id":"1","command":"fly","state":"success"}""").command)
    }

    @Test
    fun chargeSettingsAreSavedPerVehicle() = runTest {
        val g = graph()
        g.signIn()
        val s = g.vehicles.chargeSettings().getOrNull()!!
        val vin = g.vehicles.garage.value.current!!.vin
        assertIs<AppError.Validation>(g.vehicles.saveChargeSettings(vin, s.copy(limitPercent = 40)).errorOrNull())
        assertIs<AppError.Validation>(g.vehicles.saveChargeSettings(vin, s.copy(scheduled = true, startMinute = 60, endMinute = 60)).errorOrNull())
        val saved = s.copy(limitPercent = 80, scheduled = true)
        assertEquals(saved, g.vehicles.saveChargeSettings(vin, saved).getOrNull())
        assertEquals(saved, g.vehicles.chargeSettings().getOrNull())
        g.vehicles.bind("LCARA100000000009")
        assertEquals(s, g.vehicles.chargeSettings().getOrNull())
    }

    @Test
    fun assistantReadsAndChangesChargeLimit() = runTest {
        val g = graph()
        g.signIn()
        val f = g.assistant["charge_limit"]!!
        suspend fun say(percent: String?) = f.execute(FunctionCall(f.name, percent?.let { mapOf("percent" to it) }.orEmpty()))
        suspend fun limit() = g.vehicles.chargeSettings().getOrNull()!!.limitPercent
        assertTrue("90%" in say(null).text)
        assertTrue("80%" in say("80%").text)
        assertEquals(80, limit())
        say("百分之七十"); assertEquals(70, limit())
        // 页面滑块只有 5 的倍数
        say("83"); assertEquals(85, limit())
        assertIs<AssistantReply.Failed>(say("30"))
        assertIs<AssistantReply.Failed>(say("满一点"))
        assertEquals(85, limit())
    }

    @Test
    fun assistantSetsChargeSchedule() = runTest {
        val g = graph()
        g.signIn()
        suspend fun say(text: String) = g.assistant.matchPattern(text)!!.let { g.assistant[it.name]!!.execute(it) }
        suspend fun now() = g.vehicles.chargeSettings().getOrNull()!!
        g.assistant["charge_limit"]!!.execute(FunctionCall("charge_limit", mapOf("percent" to "80")))
        assertTrue("23:00 到第二天 07:00" in say("每天晚上十一点到早上七点充电").text)
        assertEquals(ChargeSettings(80, true, 23 * 60, 7 * 60), now(), "充电上限不能被改掉")
        say("帮我预约中午12点到14点充电")
        assertEquals(ChargeSettings(80, true, 12 * 60, 14 * 60), now())
        assertIs<AssistantReply.Failed>(say("每天8点到8点充电"))
        g.assistant["charge_schedule_off"]!!.execute(FunctionCall("charge_schedule_off"))
        assertEquals(ChargeSettings(80, false, 12 * 60, 14 * 60), now())
    }

    /** 点能力列表里的一条，不能照着示例里的取值直接改用户的设置 */
    @Test
    fun abilityListNeverChangesSettingsWithSampleValues() {
        val g = graph()
        g.assistant.functions.filter { f -> f.risk != FunctionRisk.QUERY && f.params.any { it.required } }.forEach { f ->
            assertTrue(f.suggestion in f.openers, "${f.name} 要写 openers")
            assertEquals(f.name, g.assistant.matchExample(f.suggestion)?.name)
        }
    }

    @Test
    fun offeredAnswersAreAcceptable() {
        val params = graph().assistant.functions.flatMap { it.params }.filter { it.replies.isNotEmpty() }
        assertTrue(params.isNotEmpty())
        params.forEach { p -> p.replies.forEach { assertTrue(p.isAnswer(it) && p.problem(it) == null, "${p.name}: $it") } }
    }

    @Test
    fun assistantSaysWhyLocationIsMissing() = runTest {
        var waited = 0L
        val slow = object : LocationProvider {
            override suspend fun current(options: LocationOptions): Location {
                waited = options.timeoutMs
                throw LocationException("timeout", "")
            }
        }
        val g = AppGraph(CoreGraph.forTest(locationProvider = slow), AppConfig(useMockApi = true))
        val text = g.assistant["charging_search"]!!.execute(FunctionCall("charging_search")).text
        assertTrue("定位超时" in text && "权限" !in text && "离你最近" !in text, text)
        assertTrue(waited <= 5_000, "对话里不能让人干等：$waited")
    }

    /** 说了条件就要按条件找；换个地点目前做不到，要说明 */
    @Test
    fun assistantFindsStationsByWish() = runTest {
        val g = AppGraph(CoreGraph.forTest(locationProvider = FakeLocationProvider()), AppConfig(useMockApi = true))
        suspend fun ask(text: String): AssistantReply.Card {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            assertEquals("charging_search", call.name, text)
            return assertIs(g.assistant[call.name]!!.execute(call), text)
        }
        fun AssistantReply.Card.all(key: String) = data["stations"]!!.jsonArray.map { it.jsonObject[key]!!.jsonPrimitive.content }
        assertTrue("离你最近" in ask("附近的充电站").text)
        assertTrue(ask("附近有空闲的充电桩吗").all("free").none { it == "0" })
        assertTrue(ask("找快充站").all("speed").all { it == "快充" })
        assertTrue("\"filter\":\"fast\"" in ask("找快充站").dsl, "点查看全部时条件要带过去")
        assertEquals(StationFilter(fastOnly = true, cheapest = true), StationWish.parse(StationWish.idsOf(StationFilter(fastOnly = true, cheapest = true))))
        val cheap = ask("最便宜的充电站在哪")
        assertTrue("价格低的排在前面" in cheap.text, cheap.text)
        assertEquals(cheap.all("price").sorted(), cheap.all("price"))
        ask("公司附近的充电站").let { assertTrue(it.text.startsWith("目前只能按你现在的位置找"), it.text) }
    }

    @Test
    fun stationsCanBeFilteredAndSorted() {
        fun station(id: String, offset: Double, cents: Long, fast: Boolean = true, free: Int = 1) = ChargingStation(id, id, "", 22.0 + offset, 113.0, free, 4, cents, fast)
        val all = listOf(station("far", 0.03, 80), station("near", 0.01, 120), station("slow", 0.02, 80, fast = false), station("full", 0.001, 50, free = 0))
        fun ids(f: StationFilter) = f.apply(all, 22.0, 113.0).map { it.station.id }
        assertEquals(listOf("full", "near", "slow", "far"), ids(StationFilter()))
        assertEquals(listOf("near", "far"), ids(StationFilter(fastOnly = true, freeOnly = true)))
        assertEquals(listOf("full", "slow", "far", "near"), ids(StationFilter(cheapest = true)))
    }

    @Test
    fun bookingCanBeRescheduled() = runTest {
        val g = graph()
        g.signIn()
        val b = g.service.serviceRepository.bookings(null, 20).getOrNull()!!.items.first { it.cancellable }
        val today = g.service.storeTime.today("")
        assertIs<AppError.Validation>(g.service.rescheduleBooking(b, today).errorOrNull())
        val moved = g.service.rescheduleBooking(b, today.plus(10, DateTimeUnit.DAY)).getOrNull()!!
        assertEquals(b.id to DateTimes.format(today.plus(10, DateTimeUnit.DAY)), moved.id to moved.date)
        assertEquals("待确认", moved.status)
        // 已取消的不能再改
        g.service.serviceRepository.cancelBooking(b.id)
        assertIs<AppError.Business>(g.service.rescheduleBooking(moved, today.plus(12, DateTimeUnit.DAY)).errorOrNull())
    }

    @Test
    fun mallAndBooking() = runTest {
        val g = graph()
        assertTrue(g.mall.mallRepository.home().first().getOrNull()!!.banners.isNotEmpty())
        val charge = g.mall.mallRepository.products("charge", null, 20).getOrNull()!!
        assertTrue(charge.items.isNotEmpty() && charge.items.all { it.categoryId == "charge" })
        assertEquals("p3", g.mall.mallRepository.product("p3").getOrNull()?.id)

        g.signIn()
        val store = g.service.serviceRepository.stores("深圳市").getOrNull()!!.first()
        // 按门店的时区算，不能用跑测试这台机器的
        val today = g.service.storeTime.today(store.timeZone)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        assertIs<AppError.Validation>(g.service.createBooking(BookingType.TEST_DRIVE, store, today, null).errorOrNull())
        assertIs<AppError.Validation>(g.service.createBooking(BookingType.MAINTENANCE, store, tomorrow, null).errorOrNull())
        assertEquals(store.name, g.service.createBooking(BookingType.TEST_DRIVE, store, tomorrow, null).getOrNull()?.storeName)
    }
}
