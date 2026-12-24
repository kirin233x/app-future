package com.carai.app.domain.message

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired

/** 助手的消息功能：未读、全部已读、免打扰、屏蔽某类消息 */
class MessageSkill(private val center: MessageCenter, private val settings: NotificationSettings) : AssistantSkill {
    override val id = "message"
    override val group = SkillGroup.MESSAGE

    private val category = FunctionParam("category", "消息类型，如：活动消息、点赞消息、评论提醒、充电提醒", required = true)

    override val functions = listOf(
        AssistantFunction(
            name = "message_unread", title = "查看未读消息", risk = FunctionRisk.QUERY,
            description = "查询未读消息数量",
            examples = listOf("有没有新消息"), requires = setOf(LoginRequired),
        ) { unread() },
        AssistantFunction(
            name = "messages_read_all", title = "全部标为已读", risk = FunctionRisk.LOW,
            description = "把所有消息标为已读",
            examples = listOf("全部已读"), requires = setOf(LoginRequired),
        ) {
            when (val r = center.markAllRead()) {
                is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
                is AppResult.Success -> AssistantReply.Text("消息都标为已读了")
            }
        },
        AssistantFunction(
            name = "dnd_on", title = "打开免打扰", risk = FunctionRisk.LOW,
            description = "打开免打扰，八小时后自动恢复；安全告警仍会提醒",
            examples = listOf("打开免打扰"),
        ) {
            settings.muteFor(MUTE_HOURS * 3600_000L)
            AssistantReply.Text("接下来 $MUTE_HOURS 小时不打扰你，车辆安全告警仍会提醒", listOf("关闭免打扰"))
        },
        AssistantFunction(
            name = "dnd_off", title = "关闭免打扰", risk = FunctionRisk.LOW,
            description = "关闭免打扰，恢复消息提醒",
            examples = listOf("关闭免打扰"),
        ) {
            settings.update { it.copy(mutedUntil = 0, quietHours = it.quietHours.copy(enabled = false)) }
            AssistantReply.Text("已恢复消息提醒")
        },
        AssistantFunction(
            name = "notify_mute", title = "屏蔽一类消息", risk = FunctionRisk.LOW,
            description = "不再接收某一类消息", params = listOf(category),
            examples = listOf("屏蔽活动消息"),
        ) { setMode(it, ReceiveMode.BLOCK) },
        AssistantFunction(
            name = "notify_unmute", title = "恢复一类消息", risk = FunctionRisk.LOW,
            description = "恢复接收某一类消息", params = listOf(category),
            examples = listOf("恢复活动消息"),
        ) { setMode(it, ReceiveMode.NOTIFY) },
    )

    private suspend fun unread(): AssistantReply {
        (center.refreshUnread() as? AppResult.Failure)?.let { return AssistantReply.Failed(it.error.userMessage) }
        val counts = center.unread.value.entries.sortedByDescending { it.value }
        if (counts.isEmpty()) return AssistantReply.Text("没有未读消息")
        return AssistantReply.Text(
            "有 ${counts.sumOf { it.value }} 条未读：" + counts.joinToString("，") { "${it.key.title} ${it.value} 条" },
            listOf("打开消息中心", "全部已读"),
        )
    }

    private fun setMode(call: FunctionCall, mode: ReceiveMode): AssistantReply {
        val said = call.arg("category").orEmpty()
        val types = MessageType.match(said)
        val allowed = types.filterNot { it.locked }
        val verb = if (mode == ReceiveMode.BLOCK) "不再接收" else "已恢复接收"
        return when {
            types.isEmpty() -> AssistantReply.Open("notification_settings", "没找到「$said」对应的类型，在这里选一下吧")
            allowed.isEmpty() -> AssistantReply.Text("安全告警关系到人身安全，不能关闭")
            else -> {
                settings.setMode(allowed, mode)
                AssistantReply.Text("$verb：" + allowed.joinToString("、") { it.title }, listOf("打开通知设置"))
            }
        }
    }

    private companion object { const val MUTE_HOURS = 8 }
}
