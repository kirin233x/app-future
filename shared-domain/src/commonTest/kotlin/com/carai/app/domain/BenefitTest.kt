package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.benefit.Coupon
import com.carai.app.domain.benefit.CouponStatus
import com.carai.app.domain.benefit.Medal
import com.carai.app.domain.report.DrivingReport
import com.carai.app.domain.report.ReportPeriod
import com.carai.app.domain.user.CheckIn
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        val usable = g.mall.benefitRepository.coupons(CouponStatus.USABLE, null, 20).getOrNull()!!.items
        assertEquals(g.user.userRepository.assets().getOrNull()!!.coupons, usable.size)
        assertTrue(usable.all { it.status == CouponStatus.USABLE })
    }

    @Test
    fun pointRecordsArePagedNewestFirst() = runTest {
        val g = graph()
        val first = g.user.userRepository.pointRecords(null, 20).getOrNull()!!
        val rest = g.user.userRepository.pointRecords(first.nextKey, 20).getOrNull()!!
        val all = first.items + rest.items
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.sortedByDescending { it.createdAtMillis }, all)
        assertTrue(all.any { it.points > 0 } && all.any { it.points < 0 })
    }

    @Test
    fun checkInOncePerDayAddsPoints() = runTest {
        val users = graph().user.userRepository
        val before = users.assets().getOrNull()!!.points
        val status = users.checkInStatus().getOrNull()!!
        assertFalse(status.checkedToday)
        val after = users.checkIn().getOrNull()!!
        assertEquals(status.streak + 1, after.streak)
        assertEquals(status.todayReward, after.todayReward, "签到前后显示的是同一天的奖励")
        assertEquals(before + after.todayReward, users.assets().getOrNull()!!.points)
        assertEquals("每日签到", users.pointRecords(null, 1).getOrNull()!!.items.single().title)
        assertIs<AppResult.Failure>(users.checkIn())
        assertEquals(before + after.todayReward, users.assets().getOrNull()!!.points)
    }

    @Test
    fun checkInRoundStartsOver() {
        val rewards = listOf(1L, 2L, 3L)
        fun done(c: CheckIn) = rewards.indices.count(c::done)
        assertEquals(0 to 0, CheckIn(0, false, rewards).let { it.todayIndex to done(it) })
        assertEquals(2 to 3, CheckIn(3, true, rewards).let { it.todayIndex to done(it) })
        // 签满一轮，第二天从头开始
        assertEquals(0 to 0, CheckIn(3, false, rewards).let { it.todayIndex to done(it) })
        assertEquals(0 to 1, CheckIn(4, true, rewards).let { it.todayIndex to done(it) })
        assertEquals(0L, CheckIn(5, true).todayReward)
    }

    @Test
    fun assistantAnswersPointsAndBooking() = runTest {
        val g = graph()
        suspend fun ask(text: String) = g.assistant.matchExample(text)!!.let { it.execute(FunctionCall(it.name)).text }
        assertTrue("${g.user.userRepository.assets().getOrNull()!!.points}" in ask("我有多少积分？"))
        val b = g.service.serviceRepository.bookings(null, 1).getOrNull()!!.items.first()
        assertTrue(b.date in ask("查预约") && b.status in ask("查预约"))
    }

    @Test
    fun profileChangeUpdatesSessionOnly() = runTest {
        val g = graph()
        val before = g.sessionManager.current!!
        assertTrue(g.user.updateProfile(nickname = "  ") is AppResult.Failure)
        assertTrue(g.user.updateProfile(nickname = "超".repeat(17)) is AppResult.Failure)
        assertEquals(before, g.sessionManager.current)
        g.user.updateProfile(avatar = "https://x/a.png")
        assertEquals(before.user.nickname, g.sessionManager.current!!.user.nickname)
        g.user.updateProfile(nickname = " 小路 ")
        // 令牌、id、手机号都不变
        assertEquals(before.copy(user = before.user.copy(nickname = "小路", avatar = "https://x/a.png")), g.sessionManager.current)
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
        val coupon = assertIs<AssistantReply.Card>(g.assistant["coupon_query"]!!.execute(FunctionCall("coupon_query")))
        assertTrue("三天内到期" in coupon.text, coupon.text)
        val coupons = coupon.data["items"]!!.jsonArray.map { it.jsonObject }
        assertEquals("warning", coupons.first()["level"]!!.jsonPrimitive.content, "快到期的在最前面")
        Regex("item\\.(\\w+)").findAll(coupon.dsl).forEach { m -> assertTrue(coupons.all { m.groupValues[1] in it }, m.value) }
        val card = assertIs<AssistantReply.Card>(g.assistant["driving_report"]!!.execute(FunctionCall("driving_report")))
        assertEquals("driving_report", card.dataKey)
        // 卡片引用的字段都要有数据
        Regex("ref:driving_report\\.(\\w+)").findAll(card.dsl).forEach { assertTrue(it.groupValues[1] in card.data, it.value) }
    }

    /** 问的是「这个月」「上个月」，不能拿近 7 天的数来答 */
    @Test
    fun assistantReportsThePeriodAskedFor() = runTest {
        val g = graph()
        suspend fun ask(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            assertEquals("driving_report", call.name, text)
            return g.assistant[call.name]!!.execute(call)
        }
        listOf("这周开了多少公里", "最近电耗怎么样", "我的驾驶评分", "近七天跑了多远").forEach { assertTrue(ask(it).text.startsWith("近 7 天"), it) }
        listOf("这个月开了多少公里", "我本月跑了多少公里", "近一个月用了多少电").forEach { assertTrue(ask(it).text.startsWith("近 30 天"), it) }
        listOf("上个月开了多少公里", "昨天开了多少公里", "今年跑了多少公里").forEach { assertTrue(ask(it).text.startsWith("只能查"), it) }
    }

    @Test
    fun drivingReportTotals() = runTest {
        val r = graph().car.drivingReportRepository.report("VIN", ReportPeriod.WEEK).getOrNull()!!
        assertEquals(7, r.buckets.size)
        assertEquals(r.energyKwh / r.distanceKm * 100, r.consumption!!, 0.001)
        assertNull(DrivingReport().consumption, "没开过车时不能除以 0")
    }
}
