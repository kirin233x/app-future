package com.carai.app.domain.community

import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired

/** 助手的社区功能。只打开编辑页并填好正文，发布永远由用户自己点 */
class CommunitySkill : AssistantSkill {
    override val id = "community"
    override val group = SkillGroup.COMMUNITY

    override val functions = listOf(
        AssistantFunction(
            name = "post_create", title = "发动态", risk = FunctionRisk.LOW,
            description = "打开发帖页面。用户说了内容就放进 content，由用户检查后自己发布",
            examples = listOf("发条动态", "发帖"),
            params = listOf(FunctionParam("content", "帖子正文，用户原话")),
            requires = setOf(LoginRequired, AgreementRequired(Agreements.COMMUNITY)),
        ) { call ->
            val content = call.arg("content")
            AssistantReply.Open("post_editor", if (content == null) "好的，写点什么吧" else "内容已经填好，检查一下就能发布", content?.let { mapOf("content" to it) }.orEmpty())
        },
        AssistantFunction(
            name = "search", title = "搜索帖子和商品", risk = FunctionRisk.LOW,
            description = "在 App 里搜索社区帖子和商城商品。不用于查找充电站、订单，也不能搜索互联网",
            examples = listOf("搜一下自驾游"), openers = listOf("搜索", "搜一下", "搜东西"),
            params = listOf(FunctionParam("keyword", "要搜的词，去掉「帮我搜」这类话", required = true, ask = "想搜什么？")),
            patterns = listOf("搜索一下{keyword}", "搜索{keyword}", "搜一下{keyword}", "搜一搜{keyword}", "搜搜{keyword}", "搜{keyword}"),
        ) { call -> search(call.arg("keyword").orEmpty()) },
    )

    private fun search(said: String): AssistantReply {
        // 「搜一下附近的充电桩」要的是地图，不是帖子
        if (CHARGING.any { it in said }) return AssistantReply.Open("charging_stations", "在充电地图里找")
        val word = SUFFIX.fold(said) { s, end -> s.removeSuffix(end) }.trim().ifEmpty { said }
        return AssistantReply.Open("search", "正在搜索「$word」", mapOf("q" to word))
    }

    private companion object {
        val CHARGING = listOf("充电站", "充电桩")
        val SUFFIX = listOf("的帖子", "的商品", "相关的内容")
    }
}
