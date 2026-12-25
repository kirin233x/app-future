package com.carai.app.domain.message

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired

/** 助手的屏蔽名单功能：按昵称屏蔽、取消屏蔽某个人，查看屏蔽了谁。屏蔽一类消息在 [MessageSkill] */
class SenderSkill(private val center: MessageCenter, private val settings: NotificationSettings) : AssistantSkill {
    override val id = "sender"
    override val group = SkillGroup.MESSAGE

    private fun name(ask: String) = FunctionParam("name", "对方的昵称，不是消息类型", required = true, ask = ask, isAnswer = ::likeName)

    override val functions = listOf(
        AssistantFunction(
            name = "sender_block", title = "屏蔽某个人", risk = FunctionRisk.LOW,
            description = "不再接收某个人的消息，并隐藏 TA 的内容。屏蔽一类消息用 notify_mute", params = listOf(name("要屏蔽谁？说昵称就行")),
            examples = listOf("屏蔽小明"), openers = listOf("屏蔽某个人", "屏蔽一个人", "拉黑一个人"),
            patterns = listOf("屏蔽一下{name}", "屏蔽{name}的消息", "屏蔽{name}", "拉黑{name}", "把{name}屏蔽了", "把{name}屏蔽掉", "把{name}拉黑", "把{name}拉黑了", "不想收到{name}的消息", "不想看到{name}的消息"),
            requires = setOf(LoginRequired),
        ) { block(it.arg("name").orEmpty()) },
        AssistantFunction(
            name = "sender_unblock", title = "取消屏蔽某个人", risk = FunctionRisk.LOW,
            description = "把某个人移出屏蔽名单。恢复一类消息用 notify_unmute", params = listOf(name("要取消屏蔽谁？")),
            examples = listOf("取消屏蔽小明"), openers = listOf("取消屏蔽某个人", "取消屏蔽一个人"),
            patterns = listOf("取消屏蔽{name}", "解除屏蔽{name}", "取消拉黑{name}", "把{name}移出黑名单", "把{name}移出屏蔽名单"),
        ) { unblock(it.arg("name").orEmpty()) },
        AssistantFunction(
            name = "sender_blocked", title = "查看屏蔽名单", risk = FunctionRisk.QUERY,
            description = "查询屏蔽了哪些人",
            examples = listOf("我屏蔽了谁", "屏蔽名单", "黑名单", "我屏蔽了哪些人", "谁被我屏蔽了", "我拉黑了谁"),
        ) { blocked() },
    )

    private suspend fun block(said: String): AssistantReply {
        find(said, settings.prefs.value.blockedSenders).singleOrNull()?.let { return AssistantReply.Text("已经屏蔽过「${it.name}」了", listOf("取消屏蔽${it.name}")) }
        // 只有给用户发过消息的人才查得到
        val page = when (val r = center.page(MessageCategory.INTERACTION, null, RECENT)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        val found = find(said, page.items.mapNotNull { it.sender })
        return when (found.size) {
            0 -> AssistantReply.Text("最近的消息里没有找到「$said」。也可以在消息中心左滑 TA 的消息，点「更多」来屏蔽", listOf("打开消息中心"))
            1 -> settings.changeByAssistant({ block(found[0]) }) { "已屏蔽「${found[0].name}」，不会再收到 TA 的消息" }
            else -> AssistantReply.Text("有几个相近的昵称，要屏蔽哪一个？", found.take(MAX_CHOICES).map { "屏蔽${it.name}" })
        }
    }

    private fun unblock(said: String): AssistantReply {
        val found = find(said, settings.prefs.value.blockedSenders)
        return when (found.size) {
            0 -> blocked("屏蔽名单里没有「$said」。")
            1 -> settings.changeByAssistant({ unblock(found[0].id) }) { "已取消屏蔽「${found[0].name}」" }
            else -> AssistantReply.Text("有几个相近的昵称，要取消屏蔽哪一个？", found.take(MAX_CHOICES).map { "取消屏蔽${it.name}" })
        }
    }

    private fun blocked(prefix: String = ""): AssistantReply {
        val all = settings.prefs.value.blockedSenders
        if (all.isEmpty()) return AssistantReply.Text(prefix + "你没有屏蔽任何人")
        val names = all.take(MAX_NAMES).joinToString("、") { it.name } + if (all.size > MAX_NAMES) " 等" else ""
        return AssistantReply.Text("${prefix}屏蔽了 ${all.size} 个人：$names", all.take(MAX_CHOICES).map { "取消屏蔽${it.name}" })
    }

    /** 昵称完全一致的优先；没有时找昵称里包含这几个字的 */
    private fun find(said: String, senders: List<MessageSender>): List<MessageSender> {
        val all = senders.distinctBy { it.id }
        val key = said.key()
        return all.filter { it.name.key() == key }.ifEmpty { all.filter { key in it.name.key() } }
    }

    private fun String.key() = filterNot { it.isWhitespace() }.lowercase()

    private companion object {
        const val RECENT = 50
        const val MAX_NAMES = 10
        const val MAX_CHOICES = 3
        /** 含这些字的多半是在说消息、在提问，或者没说清是谁 */
        val NOT_NAMES = listOf("消息", "通知", "提醒", "推送", "所有", "全部", "任何", "一切", "除", "以外", "只", "吗", "怎么", "什么", "哪", "谁", "功能", "这个", "那个", "某", "一个人", "名单")

        fun likeName(said: String) = said.length <= 20 && said !in listOf("他", "她", "它", "TA", "ta") && NOT_NAMES.none { it in said } && MessageType.match(said).isEmpty()
    }
}
