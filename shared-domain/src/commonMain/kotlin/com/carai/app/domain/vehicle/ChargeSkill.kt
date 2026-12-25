package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.clockParam
import com.carai.app.domain.assistant.clockRangeText
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.assistant.understand.SpokenTime
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import kotlin.math.roundToInt

/** 助手的充电设置功能：充电上限、每天的预约充电时段 */
class ChargeSkill(private val vehicles: VehicleManager) : AssistantSkill {
    override val id = "charge"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = "charge_limit", title = "充电上限", risk = FunctionRisk.LOW,
            description = "查看或修改车辆的充电上限（充到百分之多少停止）。用户没说数值时只查看，不修改。不用于查找充电站",
            examples = listOf("查看充电上限", "充电上限是多少", "充电上限", "充到多少停"),
            params = listOf(FunctionParam("percent", "要改成的上限，${ChargeSettings.MIN_LIMIT} 到 ${ChargeSettings.MAX_LIMIT} 之间的数字；用户没说就不传", problem = ::percentProblem)),
            patterns = listOf(
                "充到{percent:number}", "充到{percent:number}就停", "充到{percent:number}停", "充到{percent:number}就行", "充电充到{percent:number}",
                "充电上限改成{percent:number}", "充电上限改为{percent:number}", "充电上限设为{percent:number}", "充电上限设置为{percent:number}", "充电上限调到{percent:number}",
            ),
            requires = CONTROL,
        ) { call ->
            val target = call.arg("percent")?.let(::parsePercent)
            if (target == null) show() else change((target / STEP).roundToInt() * STEP)
        },
        AssistantFunction(
            name = "charge_schedule", title = "预约充电", risk = FunctionRisk.LOW,
            description = "设置车辆每天的充电时段并打开预约充电",
            examples = listOf("每天晚上十一点到早上七点充电"), openers = listOf("预约充电", "定时充电", "设置预约充电"),
            params = listOf(clockParam("from", "从几点开始充", listOf("晚上十点", "晚上十一点"), start = true), clockParam("to", "充到几点", listOf("早上六点", "早上七点"))),
            patterns = listOf("预约{from}到{to}充电", "{from}到{to}充电", "{from}至{to}充电") +
                listOf("预约充电", "充电时间").flatMap { listOf("${it}改成{from}到{to}", "把${it}改成{from}到{to}", "把${it}设成{from}到{to}") },
            requires = CONTROL,
        ) { call -> schedule(call.arg("from").orEmpty(), call.arg("to").orEmpty()) },
        AssistantFunction(
            name = "charge_schedule_off", title = "关闭预约充电", risk = FunctionRisk.LOW,
            description = "关闭每天的预约充电，插枪就充",
            examples = listOf("关闭预约充电", "取消预约充电", "关闭定时充电", "取消定时充电"), requires = CONTROL,
        ) { save({ it.copy(scheduled = false) }) { "已关闭预约充电，插上充电枪就开始充" } },
    )

    private suspend fun show(): AssistantReply = when (val r = vehicles.chargeSettings()) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> AssistantReply.Text("充电上限是 ${r.value.limitPercent}%，${if (r.value.scheduled) "每天 ${clockRangeText(r.value.startMinute, r.value.endMinute)} 充电" else "没有开启预约充电"}", listOf(OPEN_PAGE))
    }

    private suspend fun change(limit: Int): AssistantReply = save({ it.copy(limitPercent = limit) }) { "充电上限已改为 ${it.limitPercent}%，车辆联网后生效" }

    private suspend fun schedule(from: String, to: String): AssistantReply {
        val (start, end) = SpokenTime.range(from, to) ?: return AssistantReply.Failed("没听清时间，可以说「晚上十一点到早上七点」")
        if (start == end) return AssistantReply.Failed("开始和结束不能是同一个时间")
        return save({ it.copy(scheduled = true, startMinute = start, endMinute = end) }) { "好的，每天 ${clockRangeText(start, end)} 充电，充到 ${it.limitPercent}% 会提前停，车辆联网后生效" }
    }

    /** 读出现在的设置，改完存回去；没改到的项保持原样 */
    private suspend fun save(change: (ChargeSettings) -> ChargeSettings, done: (ChargeSettings) -> String): AssistantReply {
        val old = when (val r = vehicles.chargeSettings()) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        val vin = vehicles.garage.value.current?.vin ?: return AssistantReply.Failed("还没有绑定车辆")
        return when (val r = vehicles.saveChargeSettings(vin, change(old))) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> AssistantReply.Text(done(r.value), listOf(OPEN_PAGE)) { restore(vin, old, r.value) }
        }
    }

    /** 换了车、或者在设置页又改过，就不动 */
    private suspend fun restore(vin: String, old: ChargeSettings, expected: ChargeSettings): AssistantReply {
        val now = vehicles.chargeSettings()
        if (now is AppResult.Failure) return AssistantReply.Failed(now.error.userMessage)
        if (vehicles.garage.value.current?.vin != vin || now.getOrNull() != expected) return AssistantReply.changedSince
        return when (val r = vehicles.saveChargeSettings(vin, old)) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> AssistantReply.Text("已恢复原来的充电设置", listOf(OPEN_PAGE))
        }
    }

    private fun percentProblem(said: String): String? {
        val target = parsePercent(said) ?: return "没听清要充到多少，请说一个数字"
        val ok = target in ChargeSettings.MIN_LIMIT.toDouble()..ChargeSettings.MAX_LIMIT.toDouble()
        return if (ok) null else "充电上限只能在 ${ChargeSettings.MIN_LIMIT}% 到 ${ChargeSettings.MAX_LIMIT}% 之间"
    }

    private fun parsePercent(text: String): Double? = SpokenNumber.parse(text.removePrefix("百分之").removeSuffix("%").removeSuffix("％"))

    private companion object {
        val CONTROL = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)
        /** 与页面滑块的档位一致 */
        const val STEP = 5
        const val OPEN_PAGE = "打开充电设置"
    }
}
