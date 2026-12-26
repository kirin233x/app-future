package com.carai.app.domain.message

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.clockParam
import com.carai.app.domain.assistant.clockRangeText
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.assistant.understand.SpokenTime
import com.carai.app.domain.router.LoginRequired
import kotlin.math.roundToInt
import kotlinx.datetime.Instant
import kotlinx.datetime.toLocalDateTime

/** 助手的消息功能：未读、全部已读、免打扰（可说多久、到几点，或每天的时段）、屏蔽某类消息、推送总开关、为什么收不到通知 */
class MessageSkill(
    private val center: MessageCenter, private val settings: NotificationSettings, private val clock: AppClock,
    /** 手机系统有没有允许 App 发通知 */
    private val systemAllowed: suspend () -> Boolean,
    private val senders: SenderSkill,
) : AssistantSkill {
    override val id = "message"
    override val group = SkillGroup.MESSAGE

    private val category = FunctionParam("category", "消息类型，如：活动消息、点赞消息、评论提醒、充电提醒", required = true, ask = "哪一类消息？", replies = listOf("活动消息", "点赞消息", "评论提醒"), isAnswer = { said -> MessageType.match(said).isNotEmpty() && EXCEPT.none { it in said } })

    override val functions = listOf(
        AssistantFunction(
            name = "message_unread", title = "查看未读消息", risk = FunctionRisk.QUERY,
            description = "查询未读消息数量；说了哪一类就列出那一类的未读，如谁评论了我",
            examples = listOf("有没有新消息"), requires = setOf(LoginRequired),
            params = listOf(
                FunctionParam(
                    "category", "只问某一类时填，如：评论、点赞、关注、订单、系统、车辆；没说就不填",
                    isAnswer = { said -> MessageType.match(said).isNotEmpty() && KINDS.any { said.endsWith(it) } }, find = { it.takeIf { s -> MessageType.match(s).isNotEmpty() } },
                ),
            ),
            patterns = listOf("有几条{category}", "有多少条{category}", "有没有{category}", "有没有新的{category}", "有新的{category}吗"),
        ) { call -> call.arg("category")?.let(MessageType::match)?.ifEmpty { null }?.let { unreadOf(it) } ?: unread() },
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
                FunctionParam(
                    "until", "静音到几点，如 明早 7:00；和小时、分钟只传一个", isAnswer = { waitFor(it) != null },
                    problem = { if (waitFor(it) == null) "没听清到几点，可以说「免打扰到明早七点」" else null },
                ),
            ),
            patterns = listOf("静音", "免打扰").flatMap { listOf("$it{hours}小时", "$it{minutes}分钟", "${it}到{until}", "今晚${it}到{until}") } +
                listOf("别打扰我", "不要打扰我", "别提醒我").flatMap { listOf("{hours}小时内$it", "{minutes}分钟内$it", "{until}前$it", "{until}之前$it") },
        ) { call ->
            // 对齐到整分：说到七点，就在 7:00:00 恢复
            call.arg("until")?.let(::waitFor)?.let { wait ->
                return@AssistantFunction change({ muteForWholeMinutes(wait) }) { "到${mutedUntilText()} 前不打扰你，车辆安全告警仍会提醒" }
            }
            val minutes = call.arg("minutes")?.let(::spoken) ?: call.arg("hours")?.let(::hoursToMinutes) ?: DEFAULT_HOURS * 60
            change({ muteFor(minutes * 60_000L) }) { "接下来 ${duration(minutes)}不打扰你，车辆安全告警仍会提醒" }
        },
        AssistantFunction(
            name = "dnd_off", title = "关闭免打扰", risk = FunctionRisk.LOW,
            description = "关闭免打扰，恢复消息提醒",
            examples = listOf("关闭免打扰", "取消免打扰", "取消每天免打扰", "关闭定时免打扰"),
        ) {
            change({ update { it.copy(mutedUntil = 0, quietHours = it.quietHours.copy(enabled = false)) } }) { "已恢复消息提醒" }
        },
        AssistantFunction(
            name = "quiet_hours", title = "定时免打扰", risk = FunctionRisk.LOW,
            description = "设置固定的免打扰时段并打开，可以是每天、工作日或周末；不是每天的，把「工作日」「周末」写在 from 前面。只是临时静音一会儿用 dnd_on",
            examples = listOf("每天晚上十点到早上七点免打扰"), openers = listOf("每天免打扰", "定时免打扰", "设置免打扰时段", "设置免打扰时间"),
            params = listOf(clockParam("from", "从几点开始", listOf("晚上十点", "晚上十一点"), start = true, clean = { daysOf(it).second }), clockParam("to", "到几点结束", listOf("早上七点", "早上八点"))),
            patterns = listOf("免打扰", "别打扰我", "不要打扰我").flatMap { listOf("{from}到{to}$it", "{from}至{to}$it") } +
                listOf("免打扰时段", "免打扰时间").flatMap { listOf("${it}改成{from}到{to}", "把${it}改成{from}到{to}", "把${it}设成{from}到{to}") },
        ) { call -> quietHours(call.arg("from").orEmpty(), call.arg("to").orEmpty()) },
        AssistantFunction(
            name = "notify_mute", title = "屏蔽一类消息", risk = FunctionRisk.LOW,
            description = "不再接收某一类消息", params = listOf(category),
            sayings = listOf("关闭安全告警", "关闭告警").associateWith { mapOf("category" to "安全告警") },
            patterns = listOf("屏蔽{category}", "不再接收{category}"),
            examples = listOf("屏蔽活动消息"), openers = listOf("屏蔽消息", "屏蔽通知", "屏蔽一类消息"),
        ) { call -> senders.blockExact(call.arg("category").orEmpty()) ?: setMode(call, ReceiveMode.BLOCK) },
        AssistantFunction(
            name = "notify_unmute", title = "恢复一类消息", risk = FunctionRisk.LOW,
            description = "恢复接收某一类消息", params = listOf(category),
            patterns = listOf("恢复接收{category}", "重新接收{category}"),
            examples = listOf("恢复活动消息"), openers = listOf("恢复消息", "恢复一类消息"),
        ) { setMode(it, ReceiveMode.NOTIFY) },
        AssistantFunction(
            name = "notify_status", title = "查看通知状态", risk = FunctionRisk.QUERY,
            description = "查询推送、免打扰、屏蔽的现状，解释为什么收不到通知或没有声音",
            examples = listOf(
                "为什么收不到通知", "收不到通知", "收不到消息", "收不到推送", "通知怎么没声音", "消息怎么没声音", "怎么没有通知", "免打扰开着吗", "现在是免打扰吗",
                "哪些消息被屏蔽了", "我屏蔽了什么", "我屏蔽了哪些消息", "通知状态",
            ),
        ) { status() },
        AssistantFunction(
            name = "push_off", title = "关闭推送", risk = FunctionRisk.LOW,
            description = "关闭全部推送，消息仍进消息中心，安全告警仍会提醒。只关一类用 notify_mute，临时关用 dnd_on",
            examples = listOf("关闭推送", "关闭所有通知", "关闭全部通知", "关闭所有消息", "关闭全部消息", "关闭通知", "关闭消息推送", "关闭消息通知", "把所有通知都关了", "把通知都关了", "只接收安全告警"),
        ) { change({ update { it.copy(enabled = false) } }) { "推送已关闭，消息仍会进消息中心，车辆安全告警仍会提醒" } },
        AssistantFunction(
            name = "push_on", title = "打开推送", risk = FunctionRisk.LOW,
            description = "打开推送总开关", examples = listOf("打开推送", "打开通知推送", "打开消息推送", "打开消息通知", "打开所有通知", "恢复推送"),
        ) {
            val allowed = systemAllowed()
            change({ update { it.copy(enabled = true) } }) { "推送已打开" + if (allowed) "" else "，但手机的系统通知没有开，请到通知设置页打开" }
        },
    )

    private fun waitFor(said: String): Int? = DateTimes.fromMillis(clock.nowMillis()).toLocalDateTime(DateTimes.timeZone()).let { SpokenTime.minutesUntil(said, it.hour * 60 + it.minute) }

    /** 改通知设置，并记下怎么改回去 */
    private fun change(edit: NotificationSettings.() -> Unit, text: NotificationSettings.() -> String) = settings.changeByAssistant(edit, text)

    /** 「工作日晚上十点」→ 工作日 +「晚上十点」；没说哪几天时为 null */
    private fun daysOf(said: String): Pair<QuietDays?, String> {
        val text = said.trim()
        val m = DAYS.find(text) ?: return (if (EVERY.containsMatchIn(text)) QuietDays.EVERY_DAY else null) to text
        return (if (m.groupValues[1].isNotEmpty()) QuietDays.WORKDAYS else QuietDays.WEEKEND) to text.drop(m.value.length)
    }

    private fun quietHours(from: String, to: String): AssistantReply {
        val (days, clock) = daysOf(from)
        val (start, end) = SpokenTime.range(clock, to) ?: return AssistantReply.Failed("没听清时间，可以说「晚上十点到早上七点」")
        if (start == end) return AssistantReply.Failed("开始和结束不能是同一个时间")
        // 没说哪几天就保持原来的
        val quiet = QuietHours(true, start, end, days ?: settings.prefs.value.quietHours.days)
        return change({ update { it.copy(quietHours = quiet) } }) { "好的，${i18nZh(quiet.days.textId)} ${clockRangeText(start, end)} 不打扰你，车辆安全告警仍会提醒" }
    }

    private suspend fun status(): AssistantReply {
        val p = settings.prefs.value
        fun titles(mode: ReceiveMode) = MessageType.entries.filter { p.modeOf(it) == mode }.joinToString("、") { i18nZh(it.textId) }.ifEmpty { null }
        val muted = settings.mutedUntilText()
        val reasons = listOfNotNull(
            "手机的系统通知没有开，收不到任何推送".takeUnless { systemAllowed() },
            "推送关着，消息只进消息中心".takeUnless { p.enabled },
            muted?.let { "临时静音到$it" },
            "${i18nZh(p.quietHours.days.textId)} ${clockRangeText(p.quietHours.startMinute, p.quietHours.endMinute)} 免打扰".takeIf { p.quietHours.enabled },
            titles(ReceiveMode.BLOCK)?.let { "不接收：$it" },
            titles(ReceiveMode.SILENT)?.let { "只进消息中心、不推送：$it" },
            "屏蔽了 ${p.blockedSenders.size} 个人的消息".takeIf { p.blockedSenders.isNotEmpty() },
        )
        val fixes = listOfNotNull("打开推送".takeUnless { p.enabled }, "关闭免打扰".takeIf { muted != null || p.quietHours.enabled }, "打开通知设置")
        return AssistantReply.Text(if (reasons.isEmpty()) "通知都开着，没有屏蔽任何消息" else "现在的通知状态：\n" + reasons.joinToString("\n"), fixes)
    }

    private suspend fun unread(): AssistantReply {
        (center.refreshUnread() as? AppResult.Failure)?.let { return AssistantReply.Failed(it.error.userMessage) }
        val counts = center.unread.value.entries.sortedByDescending { it.value }
        if (counts.isEmpty()) return AssistantReply.Text("没有未读消息")
        return AssistantReply.Text(
            "有 ${counts.sumOf { it.value }} 条未读：" + counts.joinToString("，") { "${i18nZh(it.key.textId)} ${it.value} 条" },
            listOf("打开消息中心", "全部已读"),
        )
    }

    /** 「谁评论了我」：只说这一类，列出最近几条的标题；正文不念，可能会交给云端大模型 */
    private suspend fun unreadOf(types: List<MessageType>): AssistantReply {
        val name = types.joinToString("、") { i18nZh(it.textId) }
        val prefs = settings.prefs.value
        if (types.all { prefs.modeOf(it) == ReceiveMode.BLOCK }) return AssistantReply.Text("你设置了不接收「$name」，所以看不到", listOf("恢复接收${types.first().keywords.first()}消息", "打开通知设置"))
        val page = when (val r = center.page(types.map { it.category }.distinct().singleOrNull(), null, RECENT)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.items.filter { it.kind in types }
        }
        val fresh = page.filterNot { it.read }
        val open = listOf("打开消息中心")
        return when {
            fresh.isNotEmpty() -> AssistantReply.Text("「$name」有 ${fresh.size} 条未读：" + fresh.take(LISTED).joinToString("；") { it.title } + if (fresh.size > LISTED) "，等等" else "", open)
            page.isNotEmpty() -> AssistantReply.Text("「$name」没有未读的。最近一条（${DateTimes.relative(Instant.fromEpochMilliseconds(page.first().createdAtMillis), clock.now())}）：${page.first().title}", open)
            else -> AssistantReply.Text("最近没有「$name」", open)
        }
    }

    private fun setMode(call: FunctionCall, mode: ReceiveMode): AssistantReply {
        val said = call.arg("category").orEmpty()
        val types = MessageType.match(said)
        val allowed = types.filterNot { it.locked }
        val verb = if (mode == ReceiveMode.BLOCK) "不再接收" else "已恢复接收"
        return when {
            types.isEmpty() -> AssistantReply.Open("notification_settings", "没找到「$said」对应的类型，在这里选一下吧")
            allowed.isEmpty() -> AssistantReply.Text("安全告警关系到人身安全，不能关闭")
            // 「打开互动消息」：没有屏蔽过就不是要恢复，是想看
            mode == ReceiveMode.NOTIFY && allowed.all { settings.prefs.value.modeOf(it) == ReceiveMode.NOTIFY } -> AssistantReply.Open(
                "message_center", "「${allowed.joinToString("、") { i18nZh(it.textId) }}」本来就在接收，打开给你看看",
                allowed.map { it.category }.distinct().singleOrNull()?.let { mapOf("category" to it.id) }.orEmpty(),
            )
            else -> change({ setMode(allowed, mode) }) { "$verb：" + allowed.joinToString("、") { i18nZh(it.textId) } }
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
        val DAYS = Regex("^(?:从|每个?)?(?:(工作日|(?:周|星期)一[到至](?:周|星期)?五)|(?:周末|周六日|周六(?:和|到|至)?周日|双休日))的?")
        val EVERY = Regex("^从?每")
        const val MAX_HOURS = 24
        /** 问某一类消息时只看最近这么多条 */
        const val RECENT = 50
        const val LISTED = 3
        /** 「有没有新的活动」问的是活动本身，「有没有新的活动消息」才是问消息 */
        val KINDS = listOf("消息", "通知", "提醒", "告警", "评论", "回复", "点赞", "赞", "粉丝", "关注")
        /** 「除了安全告警都屏蔽」说的是反过来的意思 */
        val EXCEPT = listOf("除", "以外", "只")
    }
}

/** 改通知设置，并让用户能说「撤销」改回去 */
internal fun NotificationSettings.changeByAssistant(edit: NotificationSettings.() -> Unit, text: NotificationSettings.() -> String): AssistantReply {
    val undo = undoable(edit)
    return AssistantReply.Text(text(), listOf("打开通知设置")) {
        if (undo()) AssistantReply.Text("已恢复原来的通知设置", listOf("打开通知设置")) else AssistantReply.changedSince
    }
}
