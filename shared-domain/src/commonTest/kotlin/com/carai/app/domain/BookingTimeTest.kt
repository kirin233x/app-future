package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.service.Booking
import com.carai.app.domain.service.BookingType
import com.carai.app.domain.service.Store
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/** 时区、跨日、手机时间不准、重复预约、取消 */
class BookingTimeTest {
    /** 北京时间 12-28 00:30，纽约还是 12-27 */
    private val clock = FixedClock(Instant.parse("2026-12-27T16:30:00Z"))
    private val backend = FaultyBackend()
    private var serverDate: String? = null
    private val graph = AppGraph(
        CoreGraph.forTest(clock = clock, httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = backend.execute(request).let { r -> serverDate?.let { HttpResponse(r.status, r.headers + ("Date" to it), r.body) } ?: r }
        }),
        AppConfig(useMockApi = false),
    ).apply { sessionManager.login(Session("mock-token-u1", user = User("u1", "u1"))) }
    private val service = graph.service
    private val shenzhen = Store("s", "店", "路")
    private suspend fun mine() = service.serviceRepository.bookings(null, 50).getOrNull()!!.items

    private suspend fun book(day: Int, store: Store = shenzhen, vin: String = "V1") = service.createBooking(BookingType.MAINTENANCE, store, LocalDate(2026, 12, day), vin)

    @Test
    fun earliestDateFollowsTheStore() = runTest {
        assertIs<AppError.Validation>(book(28).errorOrNull(), "北京已经是 28 号")
        val newYork = shenzhen.copy(timeZone = "America/New_York")
        assertNotNull(book(28, newYork).getOrNull(), "纽约还是 27 号")
        assertEquals(LocalDate(2026, 12, 29), service.storeTime.earliest("不认识的时区"))
        assertEquals(LocalDate(2026, 12, 29), service.storeTime.earliest(""))
    }

    /** 选好日期后页面开着过了零点 */
    @Test
    fun pickedDateExpiresAtMidnight() = runTest {
        val booking = Booking("b2", BookingType.TEST_DRIVE, "店", "2026-12-30", "已确认", cancellable = true)
        clock.advanceMillis(24 * 3_600_000L)
        assertIs<AppError.Validation>(book(29).errorOrNull())
        assertIs<AppError.Validation>(service.rescheduleBooking(booking, LocalDate(2026, 12, 29)).errorOrNull())
        assertTrue(backend.requests.isEmpty())
    }

    @Test
    fun wrongPhoneClockDoesNotMatter() = runTest {
        // 服务器已经是 30 号，手机慢了两天
        serverDate = "Wed, 30 Dec 2026 04:00:00 GMT"
        mine()
        assertEquals(LocalDate(2026, 12, 31), service.storeTime.earliest(shenzhen.timeZone))
        assertIs<AppError.Validation>(book(29).errorOrNull())
    }

    @Test
    fun sameBookingIsNeverMadeTwice() = runTest {
        val before = mine().size
        val submit = service.createBooking
        val date = LocalDate(2026, 12, 30)
        val stop = backend.loseReply("POST")
        assertIs<AppError.Network>(submit(BookingType.MAINTENANCE, shenzhen, date, "V1").errorOrNull())
        stop()
        assertNotNull(submit(BookingType.MAINTENANCE, shenzhen, date, "V1").getOrNull(), "上一次其实已经成功")
        assertEquals(before + 1, mine().size)

        // 换个入口又约同一天：服务端拒绝；换一辆车可以；取消后可以重新约
        assertEquals(40902, assertIs<AppError.Business>(book(30).errorOrNull()).code)
        assertNotNull(book(30, vin = "V2").getOrNull())
        service.serviceRepository.cancelBooking(mine().first { it.date == "2026-12-30" && it.cancellable && it.type == BookingType.MAINTENANCE }.id)
        assertNotNull(book(30, vin = "V2").getOrNull())
    }
}
