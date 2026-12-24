package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import kotlin.math.roundToInt

/** 助手的充电设置功能：查看、修改充电上限。预约时段在页面里改 */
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
            requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired),
        ) { call ->
            val target = call.arg("percent")?.let(::parsePercent)
            if (target == null) show() else change((target / STEP).roundToInt() * STEP)
        },
    )

    private suspend fun show(): AssistantReply = when (val r = vehicles.chargeSettings()) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> AssistantReply.Text("充电上限是 ${r.value.limitPercent}%，${if (r.value.scheduled) "已开启" else "没有开启"}预约充电", listOf(OPEN_PAGE))
    }

    private suspend fun change(limit: Int): AssistantReply {
        val saved = vehicles.chargeSettings().flatMap { old ->
            vehicles.garage.value.current?.let { vehicles.saveChargeSettings(it.vin, old.copy(limitPercent = limit)) } ?: AppResult.Success(old)
        }
        return when (saved) {
            is AppResult.Failure -> AssistantReply.Failed(saved.error.userMessage)
            is AppResult.Success -> AssistantReply.Text("充电上限已改为 ${saved.value.limitPercent}%，车辆联网后生效", listOf(OPEN_PAGE))
        }
    }

    private fun percentProblem(said: String): String? {
        val target = parsePercent(said) ?: return "没听清要充到多少，请说一个数字"
        val ok = target in ChargeSettings.MIN_LIMIT.toDouble()..ChargeSettings.MAX_LIMIT.toDouble()
        return if (ok) null else "充电上限只能在 ${ChargeSettings.MIN_LIMIT}% 到 ${ChargeSettings.MAX_LIMIT}% 之间"
    }

    private fun parsePercent(text: String): Double? = SpokenNumber.parse(text.removePrefix("百分之").removeSuffix("%").removeSuffix("％"))

    private companion object {
        /** 与页面滑块的档位一致 */
        const val STEP = 5
        const val OPEN_PAGE = "打开充电设置"
    }
}
