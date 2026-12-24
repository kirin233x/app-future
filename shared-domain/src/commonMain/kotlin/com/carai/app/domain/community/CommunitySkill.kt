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
    )
}
