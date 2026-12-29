package com.carai.app.domain.charging

import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.time.AppClock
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
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleManager
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 助手查充电花费：「这个月充电花了多少钱」「上个月充了多少度电」 */
class ChargingHistorySkill(private val history: ChargingHistoryRepository, private val vehicles: VehicleManager, private val clock: AppClock) : AssistantSkill {
    override val id = "charging_history"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = "charging_cost", title = "查充电花费", risk = FunctionRisk.QUERY,
            description = "查询这个月或上个月充了多少度电、花了多少钱、和油车比省了多少",
            examples = ASKS.map { "这个月$it" } + ASKS + "充电花了多少钱",
            params = listOf(FunctionParam("month", "哪个月，不填是这个月", options = listOf(LAST_MONTH))),
            sayings = ASKS.flatMap { listOf("上个月$it", "上月$it") }.associateWith { mapOf("month" to LAST_MONTH) },
            requires = setOf(LoginRequired, VehicleRequired),
            output = QueryOutput(
                "一个自然月", "充电记录", validMinutes = null, access = "授权用车需要「查看记录」权限",
                fields = arrayOf(text("month", "哪个月"), number("times", "充电次数", "次"), number("energy_kwh", "充电量", "度"), number("cost_yuan", "花费", "元", "费用", "电费", "花了"), number("saved_yuan", "比开油车省的钱", "元", "省了", "省下", "节省")),
            ),
        ) { summary(it.arg("month") == LAST_MONTH) },
    )

    private suspend fun summary(last: Boolean): AssistantReply {
        val month = YearMonth.of(DateTimes.today(clock = clock)).plus(if (last) -1 else 0)
        val name = if (last) "上个月" else "这个月"
        return when (val r = vehicles.currentFor(SharePermission.RECORDS).flatMap { history.month(it.vin, month) }) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> {
                val m = r.value
                if (m.records.isEmpty()) return AssistantReply.Text("${name}没有充电记录", listOf(OPEN), data = buildJsonObject { put("month", name); put("times", 0) })
                val saved = m.savedCents?.takeIf { it > 0 }?.let { "，比开油车大约省 ${Formats.price(it)}" }.orEmpty()
                AssistantReply.Text("${name}充了 ${m.records.size} 次，共 ${Formats.number(m.energyKwh, 1)} 度电，花了 ${Formats.price(m.costCents)}$saved", listOf(OPEN), data = buildJsonObject {
                    put("month", name)
                    put("times", m.records.size)
                    put("energy_kwh", m.energyKwh)
                    put("cost_yuan", m.costCents / 100.0)
                    m.savedCents?.takeIf { it > 0 }?.let { put("saved_yuan", it / 100.0) }
                })
            }
        }
    }

    private companion object {
        const val LAST_MONTH = "last"
        const val OPEN = "打开充电统计"
        val ASKS = listOf("充电花了多少钱", "电费多少", "电费是多少", "充了多少度电", "充了多少电", "充了几次电")
    }
}
