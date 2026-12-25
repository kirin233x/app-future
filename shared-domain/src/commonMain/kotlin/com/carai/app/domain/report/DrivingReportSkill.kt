package com.carai.app.domain.report

import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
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

/** 助手的行车报告：近 7 天或近 30 天的里程、电耗、评分，用卡片回答 */
class DrivingReportSkill(private val reports: DrivingReportRepository, private val vehicles: VehicleManager) : AssistantSkill {
    override val id = "driving_report"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = DATA_KEY, title = "查看行车情况", risk = FunctionRisk.QUERY,
            description = "查询近 7 天或近 30 天的行驶里程、百公里电耗、行驶时长和驾驶评分；查不了更早的，也不能指定某一天",
            examples = listOf("这周开了多少公里", "最近电耗怎么样", "我的驾驶评分"),
            sayings = listOf("这个月", "上个月", "上周", "今天", "昨天", "今年").flatMap { p -> listOf("${p}开了多少公里" to p, "${p}跑了多少公里" to p) }.associate { (text, p) -> text to mapOf("period" to p) },
            params = listOf(FunctionParam("period", "week = 近 7 天，month = 近 30 天；不填是近 7 天", find = { PERIOD.find(it)?.value })),
            requires = setOf(LoginRequired, VehicleRequired),
        ) { summary(it.arg("period")) },
    )

    private suspend fun summary(said: String?): AssistantReply {
        val period = when {
            said == null || WEEK.matches(said) -> ReportPeriod.WEEK
            MONTH.matches(said) -> ReportPeriod.MONTH
            else -> return AssistantReply.Text("只能查近 7 天和近 30 天的行车情况", listOf("这周开了多少公里", "这个月开了多少公里"))
        }
        // 助手可能在爱车页加载之前就被打开
        if (!vehicles.garage.value.loaded) (vehicles.refresh() as? AppResult.Failure)?.let { return AssistantReply.Failed(it.error.userMessage) }
        val vin = vehicles.garage.value.current?.vin ?: return AssistantReply.Open("bind_vehicle", "还没有绑定车辆，先绑定一台吧")
        return when (val r = reports.report(vin, period)) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> reply(r.value, period)
        }
    }

    private fun reply(r: DrivingReport, period: ReportPeriod): AssistantReply {
        val consumption = r.consumption ?: return AssistantReply.Text("${period.title}没有行驶记录")
        val text = "${period.title}开了 ${Formats.number(r.distanceKm, 1)} 公里，百公里 ${Formats.number(consumption, 1)} 度电"
        return AssistantReply.Card(text, DATA_KEY, r.toData(consumption, period), card(period))
    }

    private fun DrivingReport.toData(consumption: Double, period: ReportPeriod): JsonObject = buildJsonObject {
        put("period", period.title)
        put("chart_title", if (period == ReportPeriod.WEEK) "每天里程" else "里程变化")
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
        val WEEK = Regex("(?i)这周|本周|这个?星期|近?一周|近?[7七]天|week")
        val MONTH = Regex("(?i)这个?月|本月|近?一个月|近?(?:30|三十)天|month")
        /** 查得了的和查不了的都要认出来：问「上个月」却答近 7 天，用户会看错 */
        val PERIOD = Regex(WEEK.pattern + "|" + MONTH.pattern + "|上个?月|上周|上个?星期|去年|今年|昨天|前天|今天|半年|一年|[0-9一二两三四五六七八九十]+月份?|[0-9一二两三四五六七八九十]+天")
        fun card(period: ReportPeriod) = """
            {"type":"Column","children":[
              {"type":"Gauge","props":{"label":"驾驶评分","value":"${'$'}ref:$DATA_KEY.score","max":"${'$'}ref:$DATA_KEY.score_max","unit":"分","variant":"ring","level":"normal"}},
              {"type":"Chart","props":{"title":"${'$'}ref:$DATA_KEY.chart_title","source":"${'$'}ref:$DATA_KEY.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.distance","unit":" km"}},
              {"type":"List","children":[
                {"type":"ListItem","props":{"title":"里程","trailing":"${'$'}ref:$DATA_KEY.distance"}},
                {"type":"ListItem","props":{"title":"电耗","trailing":"${'$'}ref:$DATA_KEY.consumption"}},
                {"type":"ListItem","props":{"title":"行驶时长","trailing":"${'$'}ref:$DATA_KEY.duration"}}]},
              {"type":"Button","props":{"label":"查看行车报告","style":"secondary"},"action":{"tool":"open_page","args":{"page":"行车报告","filter":"${period.id}"}}}
            ]}
        """.trimIndent()
    }
}
