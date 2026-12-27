package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.StatusTopic
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.domain.vehicle.VehicleStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 问车况的某一样时，回答的第一句就得是那一样 */
class StatusTopicTest {
    @Test
    fun hearsWhatIsAskedAbout() {
        val g = AppGraph(CoreGraph.forTest(), AppConfig())
        mapOf(
            "左前轮胎压多少" to "tires", "胎压正常吗" to "tires", "后备箱关了吗" to "trunk", "车窗关了吗" to "windows", "空调开着吗" to "ac",
            "车里现在多少度" to "cabin", "还有多久充满" to "charging", "车还能跑多少公里" to "range", "总里程多少" to "odometer",
            "车锁了吗" to "doors", "左后门关了吗" to "doors", "现在电量多少" to "battery",
            // 问整体情况时不带内容
            "我的车现在怎么样" to null, "看看车况" to null,
        ).forEach { (text, about) ->
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            assertEquals("vehicle_status" to about, call.name to call.arg("about"), text)
        }
        assertEquals("trunk,windows", StatusTopic.find("车窗和后备箱关了吗"))
    }

    @Test
    fun answersEachTopic() {
        val s = VehicleStatus(
            "VIN", 72, 398.6, 12_345.0, locked = false, trunkOpen = true, cabinCelsius = 31.0,
            tires = listOf(TirePressure("左前", 250), TirePressure("右前", 180, normal = false)),
            reported = StatusPart.entries.associate { it.id to 1L },
        )
        assertEquals("车门没有上锁", StatusTopic.DOORS.answer(s, 0))
        assertEquals("后备箱没有关", StatusTopic.TRUNK.answer(s, 0))
        assertEquals("车窗已经关了", StatusTopic.WINDOWS.answer(s, 0))
        assertEquals("胎压异常：右前 180 kPa；胎压正常：左前 250 kPa", StatusTopic.TIRES.answer(s, 0))
        assertEquals("胎压正常：左前 250 kPa", StatusTopic.TIRES.answer(s.copy(tires = s.tires.take(1)), 0))
        assertEquals("暂时没有胎压数据", StatusTopic.TIRES.answer(s.copy(tires = emptyList()), 0))
        assertEquals("现在没有在充电，电量 72%", StatusTopic.CHARGING.answer(s, 0))
        assertTrue("35 分钟" in StatusTopic.CHARGING.answer(s.copy(charging = true, chargeMinutesLeft = 35), 0))
        // 云端给的取值不可信，认不出的忽略
        assertEquals(listOf(StatusTopic.AC), StatusTopic.parse("ac, x,ac"))
    }
}
