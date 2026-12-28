package com.carai.app.domain

import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.trip.Trip
import com.carai.app.domain.trip.TripRange
import com.carai.app.domain.trip.TripRepository
import com.carai.app.domain.trip.TripSummaries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant

class TripSummaryTest {
    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).toInstant(DateTimes.timeZone()).toEpochMilliseconds()
    private fun trip(id: String, date: LocalDate, hour: Int, km: Double) = at(date, hour).let { Trip(id, it, it + 1_800_000, distanceKm = km, energyKwh = km * 0.15) }

    /** 每页 [size] 条，新的在前 */
    private class Trips(private val all: List<Trip>, private val size: Int = 2, private val overlap: Int = 0) : TripRepository {
        var pages = 0
        override suspend fun trips(vin: String, cursor: String?, size: Int): AppResult<Page<Trip>> {
            pages++
            val from = cursor?.toInt() ?: 0
            return AppResult.Success(Page(all.drop(from).take(this.size), (from + this.size - overlap).takeIf { it < all.size - overlap }?.toString()))
        }
        override suspend fun trip(vin: String, id: String) = error("不用")
        override suspend fun delete(vin: String, id: String) = error("不用")
    }

    /** 2026-12-23 是周三 */
    private val today = LocalDate(2026, 12, 23)
    private suspend fun bench() = AssistantBench().apply { clock.current = LocalDateTime(2026, 12, 23, 9, 0).toInstant(DateTimes.timeZone()); signIn() }

    @Test
    fun rangesFollowTheCalendar() {
        fun days(r: TripRange) = r.days(today).let { "${it.start}..${it.endInclusive}" }
        assertEquals("2026-12-21..2026-12-23", days(TripRange.THIS_WEEK))
        assertEquals("2026-12-14..2026-12-20", days(TripRange.LAST_WEEK))
        assertEquals("2026-12-17..2026-12-23", days(TripRange.LAST_7_DAYS))
        assertEquals("2026-12-10..2026-12-16", days(TripRange.PREVIOUS_7_DAYS))
        assertEquals("2026-12-22..2026-12-22", days(TripRange.YESTERDAY))
    }

    /** 边界那天算进来，翻页重复的只算一次，翻过了就停 */
    @Test
    fun addsUpByDay() = runTest {
        val b = bench()
        val all = listOf(
            trip("a", today, 8, 10.0), trip("b", LocalDate(2026, 12, 21), 0, 5.5), trip("c", LocalDate(2026, 12, 20), 23, 7.0),
            trip("d", LocalDate(2026, 12, 14), 0, 3.0), trip("e", LocalDate(2026, 12, 13), 23, 100.0), trip("f", LocalDate(2026, 12, 1), 9, 100.0), trip("g", LocalDate(2026, 11, 1), 9, 100.0),
        )
        val repo = Trips(all, size = 3, overlap = 1)
        val trips = TripSummaries(repo, b.graph.vehicles, b.clock)
        val week = assertNotNull(trips.of(TripRange.THIS_WEEK).getOrNull())
        assertEquals(listOf(5.5, 0.0, 10.0), week.days.map { it.distanceKm }, "没开车的那天是 0")
        assertEquals(1, repo.pages, "够了就不再翻页")
        val last = assertNotNull(trips.of(TripRange.LAST_WEEK).getOrNull())
        assertEquals(7, last.days.size)
        assertEquals(10.0, last.distanceKm)
        assertEquals(2, last.trips)
        val none = assertNotNull(trips.of(TripRange.YESTERDAY).getOrNull())
        assertEquals(0, none.trips)
        assertNull(none.consumption, "没开车就没有电耗，不是 0")
    }

    /** 查不全时说清楚，不能给一个偏小的数 */
    @Test
    fun incompleteResultsAreNotGiven() = runTest {
        val b = bench()
        val many = List(50) { trip("t$it", today, 8, 1.0) }
        assertIs<AppResult.Failure>(TripSummaries(Trips(many), b.graph.vehicles, b.clock).of(TripRange.TODAY))
    }

    /** 说「今天」「昨天」「上周」就查那几天，不拿近 7 天的数来答 */
    @Test
    fun assistantAnswersTheDayAskedFor() = runTest {
        val b = bench()
        mapOf("今天开了多少公里" to "今天", "昨天跑了多远" to "昨天", "上周开了多少公里" to "上周").forEach { (said, title) ->
            val s = b.graph.assistantSession()
            s.send(said)
            val m = s.messages.value.last()
            val text = (m as? AssistantMessage.Card)?.text ?: (m as AssistantMessage.Reply).text
            assertEquals(title, text.take(title.length), text)
        }
    }
}
