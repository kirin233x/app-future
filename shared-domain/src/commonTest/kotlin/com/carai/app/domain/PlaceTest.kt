package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.location.CoordType
import com.carai.app.core.location.FakeLocationProvider
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationException
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.contract.Place
import com.carai.app.domain.contract.PlaceSource
import com.carai.app.domain.service.ChargingStation
import com.carai.app.domain.service.Store
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.place
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** 手机、车辆、充电站、门店的位置：来源、坐标系、时间、精度各不相同，用的时候不能混 */
class PlaceTest {
    private val clock = FixedClock(DateTimes.fromMillis(NOW))
    private val provider = FakeLocationProvider(Location(22.5, 113.9, accuracy = 20.0, timeMillis = NOW))
    private val places = AppGraph(CoreGraph.forTest(clock = clock, locationProvider = provider), AppConfig(useMockApi = true)).service.places

    private fun status(lat: Double, lng: Double, reported: Map<String, Long> = mapOf("location" to 5L)) =
        VehicleStatus("V", 1, 1.0, 1.0, latitude = lat, longitude = lng, locationAccuracy = 300.0, address = "B2", reported = reported)

    @Test
    fun eachSourceKeepsItsOwnMeaning() = runTest {
        val phone = places.locate().getOrNull()!!
        val car = status(22.5, 113.9).place("我的车")!!
        val station = ChargingStation("s", "站", "路", 22.5, 113.9, 1, 1, 1).place!!
        val store = Store("s", "店", "路", latitude = 22.5, longitude = 113.9).place!!
        assertEquals(
            listOf(PlaceSource.PHONE, PlaceSource.VEHICLE, PlaceSource.STATION, PlaceSource.STORE),
            listOf(phone, car, station, store).map { it.source },
        )
        assertEquals(listOf(NOW, 5L, 0L, 0L), listOf(phone, car, station, store).map { it.location.timeMillis }, "车的位置是上报时的")
        assertEquals(listOf(20.0, 300.0, -1.0, -1.0), listOf(phone, car, station, store).map { it.location.accuracy })
        // 手机原始定位是 WGS84，已经转成地图用的；接口里的坐标本来就是，不能再转一次
        assertNotEquals(22.5, phone.gcj02.latitude)
        assertEquals(22.5, station.gcj02.latitude)
        assertTrue(listOf(phone, car, station, store).all { it.gcj02.coordType == CoordType.GCJ02 })
        assertEquals(0.0, car.metersTo(station), 0.1)
        assertTrue(Place("原始坐标", "", PlaceSource.PHONE, Location(22.5, 113.9, coordType = CoordType.WGS84)).metersTo(station) > 300, "不同坐标系先统一再算")
    }

    @Test
    fun unusableCoordinatesCannotBeNavigatedTo() {
        assertNull(status(0.0, 0.0).place("车"))
        assertNull(status(22.5, 113.9, reported = emptyMap()).place("车"), "没有上报过位置")
        assertNull(ChargingStation("s", "站", "", 122.0, 113.9, 1, 1, 1).place)
        assertNull(Store("s", "店", "").place)
    }

    @Test
    fun oldPhoneLocationIsNotHere() = runTest {
        assertNull(places.recent())
        places.locate()
        assertNotNull(places.recent())
        clock.advanceMillis(6 * 60_000)
        assertNull(places.recent(), "几分钟前的位置，人可能已经走远")
        provider.error = LocationException("disabled", "")
        assertNull(places.locate().getOrNull())
        assertEquals(PlaceSource.DEFAULT, places.default.source)
    }

    /** 不给定位权限也能搜地点，选的结果能导航、能发到车 */
    @Test
    fun pickedPlaceWorksWithoutLocationPermission() = runTest {
        provider.error = LocationException("denied", "")
        val g = ownerGraph()
        assertNull(places.recent())
        val byName = g.service.places.search(" 科技园 ", null).getOrNull()!!.single()
        assertEquals(PlaceSource.SEARCH, byName.source)
        val byAddress = g.service.places.search("深圳市南山区科苑路 15 号", null).getOrNull()!!.single()
        assertEquals(byName, byAddress)
        assertNotNull(g.carApi.sendDestination(byName).getOrNull())
        assertTrue(g.service.places.search("不存在的地方", null).getOrNull()!!.isEmpty())
    }

    /** 有的结果没有坐标，选了也去不了，不给用户看 */
    @Test
    fun resultsWithoutCoordinatesAreDropped() = runTest {
        val engine = MockHttpEngine().route(HttpMethod.GET, "/places") {
            assertEquals(listOf("a", null, null), listOf(it.query("keyword"), it.query("lat"), it.query("lng")))
            MockHttpEngine.json(200, """{"code":0,"data":[{"name":"有","latitude":1.0,"longitude":2.0},{"name":"没有"},{"name":"错的","latitude":100.0,"longitude":2.0}]}""")
        }
        val service = AppGraph(CoreGraph.forTest(httpEngine = engine), AppConfig(useMockApi = false)).service
        assertEquals(3, service.placeRepository.search("a", null, null).getOrNull()!!.size)
        assertEquals(listOf("有"), service.places.search("a", null).getOrNull()!!.map { it.name })
    }

    private companion object {
        const val NOW = 1_800_000_000_000
    }
}
