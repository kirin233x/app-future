package com.carai.app.domain.feedback

import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired

/** 助手的意见反馈功能：把用户的话填进反馈页 */
class FeedbackSkill : AssistantSkill {
    override val id = "feedback"
    override val group = SkillGroup.SERVICE

    override val functions = listOf(
        AssistantFunction(
            name = "feedback_create", title = "意见反馈", risk = FunctionRisk.LOW,
            description = "打开意见反馈页面。用户说了具体问题就放进 content，由用户补充后自己提交",
            examples = listOf("我要反馈问题", "意见反馈"),
            params = listOf(FunctionParam("content", "问题描述，用户原话")),
            requires = setOf(LoginRequired),
        ) { call ->
            val content = call.arg("content")
            AssistantReply.Open("feedback", if (content == null) "说说遇到了什么问题" else "已经帮你填好了，可以再补充截图", content?.let { mapOf("content" to it) }.orEmpty())
        },
    )
}
