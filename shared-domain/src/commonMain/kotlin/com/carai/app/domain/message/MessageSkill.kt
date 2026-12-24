package com.carai.app.domain.message

import com.carai.app.core.result.AppResult
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.assistant.understand.SpokenTime
import com.carai.app.domain.router.LoginRequired
import kotlin.math.roundToInt

/** 助手的消息功能：未读、全部已读、免打扰（可说多久，或每天的时段）、屏蔽某类消息 */
class MessageSkill(private val center: MessageCenter, private val settings: NotificationSettings) : AssistantSkill {
    override val id = "message"
    override val group = SkillGroup.MESSAGE

    private val category = FunctionParam("category", "消息类型，如：活动消息、点赞消息、评论提醒、充电提醒", required = true, ask = "哪一类消息？比如活动消息、点赞、评论提醒", isAnswer = { MessageType.match(it).isNotEmpty() })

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
            description = "临时不提醒消息，到时间自动恢复；安全告警仍会提醒。用户没说多久时是 $DEFAULT_HOURS 小时",
            examples = listOf("打开免打扰"),
            params = listOf(
                FunctionParam("hours", "多少小时，可以是小数；用户没说就不传", problem = { muteProblem(hoursToMinutes(it)) }),
                FunctionParam("minutes", "多少分钟，和小时只传一个", problem = { muteProblem(spoken(it)) }),
            ),
            patterns = listOf("静音", "免打扰").flatMap { listOf("$it{hours}小时", "$it{minutes}分钟") } +
                listOf("别打扰我", "不要打扰我", "别提醒我").flatMap { listOf("{hours}小时内$it", "{minutes}分钟内$it") },
        ) { call ->
            val minutes = call.arg("minutes")?.let(::spoken) ?: call.arg("hours")?.let(::hoursToMinutes) ?: DEFAULT_HOURS * 60
            settings.muteFor(minutes * 60_000L)
            AssistantReply.Text("接下来 ${duration(minutes)}不打扰你，车辆安全告警仍会提醒", listOf("关闭免打扰"))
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
            name = "quiet_hours", title = "每天定时免打扰", risk = FunctionRisk.LOW,
            description = "设置每天固定的免打扰时段并打开。只是临时静音一会儿用 dnd_on",
            examples = listOf("每天晚上十点到早上七点免打扰"), openers = listOf("每天免打扰", "定时免打扰", "设置免打扰时段", "设置免打扰时间"),
            params = listOf(clockParam("from", "从几点开始"), clockParam("to", "到几点结束")),
            patterns = listOf("免打扰", "别打扰我", "不要打扰我").flatMap { listOf("每天{from}到{to}$it", "{from}到{to}$it") } +
                listOf("免打扰时段改成{from}到{to}", "免打扰时间改成{from}到{to}"),
        ) { call -> quietHours(call.arg("from").orEmpty(), call.arg("to").orEmpty()) },
        AssistantFunction(
            name = "notify_mute", title = "屏蔽一类消息", risk = FunctionRisk.LOW,
            description = "不再接收某一类消息", params = listOf(category),
            examples = listOf("屏蔽活动消息"), openers = listOf("屏蔽消息", "屏蔽通知", "屏蔽一类消息"),
        ) { setMode(it, ReceiveMode.BLOCK) },
        AssistantFunction(
            name = "notify_unmute", title = "恢复一类消息", risk = FunctionRisk.LOW,
            description = "恢复接收某一类消息", params = listOf(category),
            examples = listOf("恢复活动消息"), openers = listOf("恢复消息", "恢复一类消息"),
        ) { setMode(it, ReceiveMode.NOTIFY) },
    )

    private fun clockParam(name: String, what: String) = FunctionParam(
        name, "免打扰$what，如 22:00", required = true, ask = "$what？比如晚上十点、早上七点半",
        isAnswer = { SpokenTime.parse(it) != null }, problem = { if (SpokenTime.parse(it) == null) "没听清$what，可以说「晚上十点」或「22:00」" else null },
    )

    private fun quietHours(from: String, to: String): AssistantReply {
        val (start, end) = SpokenTime.range(from, to) ?: return AssistantReply.Failed("没听清时间，可以说「晚上十点到早上七点」")
        if (start == end) return AssistantReply.Failed("开始和结束不能是同一个时间")
        settings.update { it.copy(quietHours = QuietHours(true, start, end)) }
        return AssistantReply.Text("好的，每天 ${clock(start)} 到${if (end < start) "第二天" else ""} ${clock(end)} 不打扰你，车辆安全告警仍会提醒", listOf("关闭免打扰", "打开通知设置"))
    }

    private fun clock(minute: Int) = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"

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

    /** 「两个半」「半」这类说法；听不懂时为 null */
    private fun hoursToMinutes(said: String): Int? = said.replace("个", "").let { if (it == "半") 0.5 else SpokenNumber.parse(it) }?.let { (it * 60).roundToInt() }

    private fun spoken(said: String): Int? = SpokenNumber.parse(said)?.roundToInt()

    private fun muteProblem(minutes: Int?): String? = when (minutes) {
        null -> "没听清要静音多久，请说一个数字"
        in 1..MAX_HOURS * 60 -> null
        else -> "静音时间只能在 1 分钟到 $MAX_HOURS 小时之间"
    }

    private fun duration(minutes: Int): String = listOfNotNull((minutes / 60).takeIf { it > 0 }?.let { "$it 小时" }, (minutes % 60).takeIf { it > 0 }?.let { "$it 分钟" }).joinToString(" ")

    private companion object {
        const val DEFAULT_HOURS = 8
        const val MAX_HOURS = 24
    }
}
