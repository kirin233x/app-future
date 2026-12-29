package com.carai.app.domain.report

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.text
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.trip.TripRange
import com.carai.app.domain.trip.TripSummaries
import com.carai.app.domain.trip.TripSummary
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleManager
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * 助手回答开车的情况。近 7 天、近 30 天的评分和电耗看行车报告；某一天、某一周的里程用行程按天合计，
 * 两段时间各查一次就能对比。
 */
class DrivingReportSkill(private val reports: DrivingReportRepository, private val trips: TripSummaries, private val vehicles: VehicleManager) : AssistantSkill {
    override val id = "driving_report"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = DATA_KEY, title = "查看行车情况", risk = FunctionRisk.QUERY,
            description = "查询近 7 天或近 30 天的行驶里程、百公里电耗、行驶时长和驾驶评分。只问某一天或某一周用 trip_summary",
            examples = listOf("这周开了多少公里", "最近电耗怎么样", "我的驾驶评分"),
            sayings = listOf("这个月", "上个月", "今年").flatMap { p -> listOf("${p}开了多少公里" to p, "${p}跑了多少公里" to p) }.associate { (text, p) -> text to mapOf("period" to p) },
            params = listOf(FunctionParam("period", "week = 近 7 天，month = 近 30 天；不填是近 7 天", find = { PERIOD.find(it)?.value })),
            requires = setOf(LoginRequired, VehicleRequired), output = REPORT_OUTPUT,
        ) { summary(it.arg("period")) },
        AssistantFunction(
            name = TRIPS, title = "查看里程", risk = FunctionRisk.QUERY,
            description = "按天合计某一天或某一周开了多少公里。要对比两段时间就分别查两次",
            examples = listOf("今天开了多少公里", "昨天开了多少公里", "上周开了多少公里"),
            sayings = listOf(TripRange.TODAY, TripRange.YESTERDAY, TripRange.LAST_WEEK).flatMap { r -> listOf("开了多少公里", "跑了多少公里", "开了多远", "跑了多远").map { r.title + it to mapOf("range" to r.id) } }.toMap(),
            params = listOf(FunctionParam("range", TripRange.entries.joinToString("，") { "${it.id} = ${it.title}" }, required = true, options = TripRange.entries.map { it.id }, ask = "想查哪天的？", replies = listOf("今天开了多少公里", "上周开了多少公里"))),
            requires = setOf(LoginRequired, VehicleRequired), output = TRIPS_OUTPUT,
        ) { call -> distance(TripRange.entries.first { it.id == call.arg("range") }) },
    )

    private suspend fun distance(range: TripRange): AssistantReply {
        val s = when (val r = trips.of(range)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        val data = s.toData()
        if (s.trips == 0) return AssistantReply.Text("${range.title}没有行程记录", data = data)
        return AssistantReply.Card("${range.title}开了 ${Formats.number(s.distanceKm, 1)} 公里，共 ${s.trips} 次", TRIPS, data, if (s.days.size == 1) DAY_CARD else WEEK_CARD)
    }

    private fun TripSummary.toData(): JsonObject = buildJsonObject {
        put("range", range.title)
        put("from", DateTimes.format(days.first().date, "M月d日"))
        put("to", DateTimes.format(days.last().date, "M月d日"))
        put("trips", trips)
        put("distance_km", distanceKm.round1())
        put("energy_kwh", energyKwh.round1())
        consumption?.let { put("kwh_per_100km", it.round1()) }
        put("duration_hours", (durationMillis / 3_600_000.0).round1())
        putJsonArray("days") {
            days.forEach { d ->
                addJsonObject {
                    put("label", DateTimes.weekdayName(d.date.dayOfWeek))
                    put("date", DateTimes.format(d.date, "M月d日"))
                    put("distance_km", d.distanceKm.round1())
                    put("trips", d.trips)
                }
            }
        }
    }

    private suspend fun summary(said: String?): AssistantReply {
        val period = when {
            said == null || WEEK.matches(said) -> ReportPeriod.WEEK
            MONTH.matches(said) -> ReportPeriod.MONTH
            else -> TripRange.entries.firstOrNull { it.title == said || it == TripRange.LAST_WEEK && LAST_WEEK.matches(said) }?.let { return distance(it) }
                ?: return noted("只能查今天、昨天、上周、近 7 天和近 30 天的行车情况", listOf("这周开了多少公里", "这个月开了多少公里"))
        }
        return when (val r = vehicles.currentFor(SharePermission.RECORDS).flatMap { reports.report(it.vin, period) }) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> reply(r.value, period)
        }
    }

    private fun reply(r: DrivingReport, period: ReportPeriod): AssistantReply {
        val consumption = r.consumption ?: return noted("${i18nZh(period.textId)}没有行驶记录")
        val text = "${i18nZh(period.textId)}开了 ${Formats.number(r.distanceKm, 1)} 公里，百公里 ${Formats.number(consumption, 1)} 度电"
        return AssistantReply.Card(text, DATA_KEY, r.toData(consumption, period), card(period))
    }

    /** 没有数据时的说明，大模型也要知道 */
    private fun noted(text: String, suggestions: List<String> = emptyList()) = AssistantReply.Text(text, suggestions, data = buildJsonObject { put(QueryOutput.NOTE, text) })

    private fun DrivingReport.toData(consumption: Double, period: ReportPeriod): JsonObject = buildJsonObject {
        put("period", i18nZh(period.textId))
        put("chart_title", if (period == ReportPeriod.WEEK) "每天里程" else "里程变化")
        put("distance_km", distanceKm.round1())
        put("kwh_per_100km", consumption.round1())
        put("duration_hours", (durationMinutes / 60.0).round1())
        put("score", score.total.roundToInt())
        put("score_max", 100)
        putJsonArray("days") { buckets.forEach { addJsonObject { put("label", it.label); put("distance_km", it.distanceKm.round1()) } } }
    }

    private companion object {
        /** 与功能名一致 */
        const val DATA_KEY = "driving_report"
        const val TRIPS = "trip_summary"

        /** 和显示的小数位一致，合计、比较时不会和看到的对不上 */
        fun Double.round1(): Double = (this * 10).roundToLong() / 10.0

        val REPORT_OUTPUT = QueryOutput(
            "近 7 天或近 30 天，含今天", "行车报告", validMinutes = null, access = "授权用车需要「查看记录」权限",
            fields = arrayOf(
                text("period", "哪段时间"), number("distance_km", "里程", "km", "开了", "跑了", "行驶了"), number("kwh_per_100km", "百公里电耗", "度", "电耗", "能耗"), number("duration_hours", "行驶时长", "小时"),
                number("score", "驾驶评分", "分"), number("score_max", "评分满分", "分"),
                text("days[].label", "哪天或哪几天"), number("days[].distance_km", "里程", "km"), text(QueryOutput.NOTE, "没有数据时的说明"),
            ),
        )
        val TRIPS_OUTPUT = QueryOutput(
            "一天或一周，按手机时区分天；不含已删除的行程，所以可能比行车报告少", "行程记录", validMinutes = null, access = "授权用车需要「查看记录」权限",
            fields = arrayOf(
                text("range", "哪段时间"), text("from", "第一天"), text("to", "最后一天"), number("trips", "行程次数", "次"), number("distance_km", "里程", "km", "开了", "跑了", "行驶了"),
                number("energy_kwh", "用电", "度"), number("kwh_per_100km", "百公里电耗", "度", "电耗", "能耗"), number("duration_hours", "行驶时长", "小时"),
                text("days[].label", "星期"), text("days[].date", "日期"), number("days[].distance_km", "当天里程", "km"), number("days[].trips", "当天次数", "次"),
            ),
        )
        /** 助手只说中文 */
        val TripRange.title: String
            get() = when (this) {
                TripRange.TODAY -> "今天"
                TripRange.YESTERDAY -> "昨天"
                TripRange.THIS_WEEK -> "这周"
                TripRange.LAST_WEEK -> "上周"
                TripRange.LAST_7_DAYS -> "近 7 天"
                TripRange.PREVIOUS_7_DAYS -> "再往前 7 天"
            }
        val LAST_WEEK = Regex("上周|上个?星期")
        val DAY_CARD = """
            {"type":"List","children":[
              {"type":"ListItem","props":{"title":"里程","trailing":"{{$TRIPS.distance_km}} 公里"}},
              {"type":"ListItem","props":{"title":"行驶时长","trailing":"{{$TRIPS.duration_hours}} 小时"}},
              {"type":"ListItem","props":{"title":"行程","trailing":"{{$TRIPS.trips}} 次"}}]}
        """.trimIndent()
        val WEEK_CARD = """{"type":"Chart","props":{"title":"{{$TRIPS.from}} 到 {{$TRIPS.to}}","source":"${'$'}ref:$TRIPS.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.distance_km","unit":" km"}}"""
        val WEEK = Regex("(?i)这周|本周|这个?星期|近?一周|近?[7七]天|week")
        val MONTH = Regex("(?i)这个?月|本月|近?一个月|近?(?:30|三十)天|month")
        /** 查得了的和查不了的都要认出来：问「上个月」却答近 7 天，用户会看错 */
        val PERIOD = Regex(WEEK.pattern + "|" + MONTH.pattern + "|上个?月|上周|上个?星期|去年|今年|昨天|前天|今天|半年|一年|[0-9一二两三四五六七八九十]+月份?|[0-9一二两三四五六七八九十]+天")
        fun card(period: ReportPeriod) = """
            {"type":"Column","children":[
              {"type":"Gauge","props":{"label":"驾驶评分","value":"${'$'}ref:$DATA_KEY.score","max":"${'$'}ref:$DATA_KEY.score_max","unit":"分","variant":"ring","level":"normal"}},
              {"type":"Chart","props":{"title":"${'$'}ref:$DATA_KEY.chart_title","source":"${'$'}ref:$DATA_KEY.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.distance_km","unit":" km"}},
              {"type":"List","children":[
                {"type":"ListItem","props":{"title":"里程","trailing":"{{$DATA_KEY.distance_km}} 公里"}},
                {"type":"ListItem","props":{"title":"电耗","trailing":"{{$DATA_KEY.kwh_per_100km}} 度 / 百公里"}},
                {"type":"ListItem","props":{"title":"行驶时长","trailing":"{{$DATA_KEY.duration_hours}} 小时"}}]},
              {"type":"Button","props":{"label":"查看行车报告","style":"secondary"},"action":{"tool":"open_page","args":{"page":"行车报告","filter":"${period.id}"}}}
            ]}
        """.trimIndent()
    }
}
