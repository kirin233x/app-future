package com.carai.app.domain.user

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.number
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 助手的积分功能 */
class PointsSkill(private val users: UserRepository) : AssistantSkill {
    override val id = "points"
    override val group = SkillGroup.SHOPPING
    override val functions = listOf(
        AssistantFunction(
            name = "points_query", title = "查积分", risk = FunctionRisk.QUERY, description = "查询账户里还有多少积分",
            examples = listOf("我有多少积分", "查积分"), requires = setOf(LoginRequired),
            output = QueryOutput("查询的时刻", "积分账户", validMinutes = 5, number("points", "积分", "分")),
        ) {
            when (val r = users.assets()) {
                is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
                is AppResult.Success -> AssistantReply.Text("你现在有 ${r.value.points} 积分", listOf("签到", "打开我的积分"), data = buildJsonObject { put("points", r.value.points) })
            }
        },
        AssistantFunction(
            name = "check_in", title = "签到", risk = FunctionRisk.LOW, description = "每日签到领积分",
            examples = listOf("签到", "帮我签到", "每日签到"), requires = setOf(LoginRequired),
        ) {
            when (val r = users.checkIn()) {
                is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
                is AppResult.Success -> AssistantReply.Text("签到成功，获得 ${r.value.todayReward} 积分，已连续签到 ${r.value.streak} 天", listOf("查积分"))
            }
        },
    )
}
