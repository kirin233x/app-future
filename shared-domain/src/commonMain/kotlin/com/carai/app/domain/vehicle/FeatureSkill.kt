package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppResult
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired

/** 助手的加热、除霜和车辆模式：按 [VehicleFeature] 自动生成「打开 / 关闭」两个功能 */
class FeatureSkill(private val vehicles: VehicleManager) : AssistantSkill {
    override val id = "vehicle_feature"
    override val group = SkillGroup.VEHICLE
    override val functions = VehicleFeature.entries.flatMap { listOf(function(it, true), function(it, false)) }

    private fun function(f: VehicleFeature, on: Boolean): AssistantFunction {
        val command = if (on) f.on else f.off
        val phrases = (if (on) listOf("打开", "开启", "开") else listOf("关闭", "关掉", "关")).map { it + f.text.zh } + "把${f.text.zh}${if (on) "打开" else "关了"}"
        return AssistantFunction(
            name = "${f.id}_${if (on) "on" else "off"}", title = command.text.zh,
            description = "远程${command.text.zh}" + if (on && f.description.isNotEmpty()) "：${f.description}" else "",
            risk = if (command.warning != null) FunctionRisk.HIGH else FunctionRisk.LOW,
            examples = phrases, requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired),
            immediate = true, chain = phrases, warning = command.warning,
        ) {
            when (val r = vehicles.control(command)) {
                is AppResult.Failure -> AssistantReply.Failed("${command.text.zh}失败：${r.error.userMessage}")
                is AppResult.Success -> AssistantReply.Text("${command.text.zh}成功", if (on && f.off.warning == null) listOf(f.off.text.zh) else emptyList())
            }
        }
    }
}
