package com.carai.app.domain.report

import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.vehicle.VehicleManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.roundToInt

/** 助手的行车报告：近 7 天的里程、电耗、评分，用卡片回答 */
class DrivingReportSkill(private val reports: DrivingReportRepository, private val vehicles: VehicleManager) : AssistantSkill {
    override val id = "driving_report"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = DATA_KEY, title = "查看行车情况", risk = FunctionRisk.QUERY,
            description = "查询近 7 天的行驶里程、百公里电耗、行驶时长和驾驶评分",
            examples = listOf("这周开了多少公里", "最近电耗怎么样", "我的驾驶评分"),
            requires = setOf(LoginRequired, VehicleRequired),
        ) { summary() },
    )

    private suspend fun summary(): AssistantReply {
        // 助手可能在爱车页加载之前就被打开
        if (!vehicles.garage.value.loaded) (vehicles.refresh() as? AppResult.Failure)?.let { return AssistantReply.Failed(it.error.userMessage) }
        val vin = vehicles.garage.value.current?.vin ?: return AssistantReply.Open("bind_vehicle", "还没有绑定车辆，先绑定一台吧")
        return when (val r = reports.report(vin, ReportPeriod.WEEK)) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> reply(r.value)
        }
    }

    private fun reply(r: DrivingReport): AssistantReply {
        val consumption = r.consumption ?: return AssistantReply.Text("近 7 天没有行驶记录")
        val text = "近 7 天开了 ${Formats.number(r.distanceKm, 1)} 公里，百公里 ${Formats.number(consumption, 1)} 度电"
        return AssistantReply.Card(text, DATA_KEY, r.toData(consumption), CARD)
    }

    private fun DrivingReport.toData(consumption: Double): JsonObject = buildJsonObject {
        put("distance", "${Formats.number(distanceKm, 1)} 公里")
        put("consumption", "${Formats.number(consumption, 1)} 度 / 百公里")
        put("duration", "${Formats.number(durationMinutes / 60.0, 1)} 小时")
        put("score", score.total.roundToInt())
        put("score_max", 100)
        putJsonArray("days") { buckets.forEach { addJsonObject { put("label", it.label); put("distance", it.distanceKm) } } }
    }

    private companion object {
        /** 与功能名一致，云端大模型按它引用数据 */
        const val DATA_KEY = "driving_report"
        val CARD = """
            {"type":"Column","children":[
              {"type":"Gauge","props":{"label":"驾驶评分","value":"${'$'}ref:$DATA_KEY.score","max":"${'$'}ref:$DATA_KEY.score_max","unit":"分","variant":"ring","level":"normal"}},
              {"type":"Chart","props":{"title":"每天里程","source":"${'$'}ref:$DATA_KEY.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.distance","unit":" km"}},
              {"type":"List","children":[
                {"type":"ListItem","props":{"title":"里程","trailing":"${'$'}ref:$DATA_KEY.distance"}},
                {"type":"ListItem","props":{"title":"电耗","trailing":"${'$'}ref:$DATA_KEY.consumption"}},
                {"type":"ListItem","props":{"title":"行驶时长","trailing":"${'$'}ref:$DATA_KEY.duration"}}]}
            ]}
        """.trimIndent()
    }
}
