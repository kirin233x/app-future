package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.benefit.Coupon
import com.carai.app.domain.benefit.CouponStatus
import com.carai.app.domain.benefit.Medal
import com.carai.app.domain.report.DrivingReport
import com.carai.app.domain.report.ReportPeriod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BenefitTest {
    private suspend fun graph() = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true)).apply { login("13812345678", MockApi.MOCK_SMS_CODE) }

    @Test
    fun couponCountMatchesAssets() = runTest {
        val g = graph()
        val usable = g.benefitRepository.coupons(CouponStatus.USABLE, null, 20).getOrNull()!!.items
        assertEquals(g.userRepository.assets().getOrNull()!!.coupons, usable.size)
        assertTrue(usable.all { it.status == CouponStatus.USABLE })
    }

    @Test
    fun pointRecordsArePagedNewestFirst() = runTest {
        val g = graph()
        val first = g.userRepository.pointRecords(null, 20).getOrNull()!!
        val rest = g.userRepository.pointRecords(first.nextKey, 20).getOrNull()!!
        val all = first.items + rest.items
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.sortedByDescending { it.createdAtMillis }, all)
        assertTrue(all.any { it.points > 0 } && all.any { it.points < 0 })
    }

    @Test
    fun expiresSoonOnlyForUsableCoupons() {
        val day = 86_400_000L
        val c = Coupon("1", "t", 100, status = CouponStatus.USABLE, expiresAtMillis = 10 * day)
        assertTrue(c.expiresSoon(8 * day))
        assertFalse(c.expiresSoon(6 * day))
        assertFalse(c.expiresSoon(11 * day))
        assertFalse(c.copy(status = CouponStatus.USED).expiresSoon(8 * day))
    }

    @Test
    fun medalProgressStaysInRange() {
        assertEquals(1f, Medal("1", "a", "", 0, 10, earnedAtMillis = 1).progress)
        assertEquals(1f, Medal("1", "a", "", 20, 10).progress)
        assertEquals(0f, Medal("1", "a", "", 3, 0).progress)
    }

    @Test
    fun assistantAnswersCouponAndReport() = runTest {
        val g = graph()
        val coupon = g.assistant["coupon_query"]!!.execute(FunctionCall("coupon_query"))
        assertTrue("三天内到期" in coupon.text, coupon.text)
        val card = assertIs<AssistantReply.Card>(g.assistant["driving_report"]!!.execute(FunctionCall("driving_report")))
        assertEquals("driving_report", card.dataKey)
        // 卡片引用的字段都要有数据
        Regex("ref:driving_report\\.(\\w+)").findAll(card.dsl).forEach { assertTrue(it.groupValues[1] in card.data, it.value) }
    }

    @Test
    fun drivingReportTotals() = runTest {
        val r = graph().drivingReportRepository.report("VIN", ReportPeriod.WEEK).getOrNull()!!
        assertEquals(7, r.buckets.size)
        assertEquals(r.energyKwh / r.distanceKm * 100, r.consumption!!, 0.001)
        assertNull(DrivingReport().consumption, "没开过车时不能除以 0")
    }
}
