package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.json.asString
import com.carai.app.core.json.path
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.flag
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.text
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * 解释控车为什么没成功。事实全部来自 [CommandDiagnoser]，这里只组织语言，全程只查询。
 * 登记的字段（结论写在 `note`）会交给大模型，所以里面没有车架号、操作人、具体时刻和服务端返回的原文，那些只显示在本地卡片上。
 */
class DiagnosisSkill(private val diagnoser: CommandDiagnoser, private val clock: AppClock) : AssistantSkill {
    override val id = "command_diagnosis"
    override val group = SkillGroup.VEHICLE

    private val about = FunctionParam("about", "问的是哪种操作，不清楚就不填", options = CommandTopic.entries.map { it.id }, find = { CommandTopic.find(it)?.id })
    private val ref = FunctionParam("ref", "卡片按钮带的编号，不要自己填")

    override val functions = listOf(
        AssistantFunction(
            name = "command_diagnose", title = "查控车失败的原因", risk = FunctionRisk.QUERY,
            description = "用户问解锁、锁车、空调、车窗、后备箱为什么没成功或刚才成功没有时用。原因标明不确定的，不能说成确定；超时和没有结果不等于失败，不要猜是信号或车的问题",
            examples = listOf("为什么我解锁不了", "为什么解锁不了", "刚才失败了吗", ASK_LATEST),
            params = listOf(
                about,
                FunctionParam("range", "查哪段时间：recent 刚才半小时 / day 近 24 小时 / yesterday 昨天，不填是近 24 小时", options = CommandPeriod.entries.map { it.id }, find = { CommandPeriod.find(it)?.id }),
                FunctionParam("way", "用什么开的：app 在手机上点 / near 走近车或用钥匙，不清楚就不填", options = listOf("app", NEAR), find = { said -> NEAR.takeIf { NEAR_WORDS.containsMatchIn(said) } }),
                FunctionParam("which", "用户说的是刚才、上次、最近一次时填 latest，不清楚就不填", options = listOf(LATEST), find = { said -> LATEST.takeIf { LATEST_WORDS.containsMatchIn(said) } }),
                ref,
            ),
            requires = OWNER,
            output = QueryOutput(
                "所问时间段里，这部手机这次登录发出的控车和服务端的用车记录；没有车端日志，也没有走近车、用钥匙开锁的记录", "车辆", validMinutes = 5, access = "查看用车记录",
                fields = arrayOf(
                    text(QueryOutput.NOTE, "结论", say = "%s"), text("command", "操作"), text("result", "结果", level = { if (it.content == "成功") "normal" else "warning" }), number("minutes_ago", "多少分钟前", "分钟"),
                    flag("cause_known", "原因是否已核实"), text("cause", "已核实的原因"),
                    text("events[].command", "操作"), text("events[].result", "结果"), text("events[].source", "依据来自哪里"), number("events[].minutes_ago", "多少分钟前", "分钟"),
                    text("gaps[]", "没有查全或不确定的地方", say = "%s"),
                ),
                claims = RESULT_CLAIMS, strict = true,
            ),
            explains = { said -> !NOT_CAR.containsMatchIn(said) && (JUST_NOW.containsMatchIn(said) || (CommandTopic.find(said) != null && NOT_DONE.containsMatchIn(said))) },
        ) { diagnose(it) },
        AssistantFunction(
            name = "command_result", title = "再查一次结果", risk = FunctionRisk.QUERY,
            description = "再查一次某次控车的结果，不会重新下发。只能放在卡片按钮上",
            examples = listOf("再查一下刚才的结果"), params = listOf(ref), requires = OWNER,
        ) { call -> recheck(call.arg("ref")) },
        AssistantFunction(
            name = "command_records", title = "查看用车记录", risk = FunctionRisk.QUERY,
            description = "打开用车记录页。只能放在卡片按钮上",
            examples = listOf("打开用车记录", "控车记录"), requires = OWNER,
        ) { AssistantReply.Open("control_records", "打开用车记录") },
        AssistantFunction(
            name = "command_support", title = "联系支持", risk = FunctionRisk.QUERY,
            description = "把查到的情况整理成反馈草稿，由用户看过后自己提交。只能放在卡片按钮上",
            examples = listOf("把控车问题反馈给客服"), params = listOf(about, ref), requires = OWNER,
        ) { support(it) },
    )

    private suspend fun diagnose(call: FunctionCall): AssistantReply {
        val topic = CommandTopic.of(call.arg("about"))
        if (call.arg("way") == NEAR) return told(
            "走近车自动解锁和用钥匙开锁不经过 App，手机里没有这类记录，查不到原因。可以试试在 App 里点解锁；还是不行的话，把情况反馈给我们。", listOf("看看车况", "把控车问题反馈给客服"),
        )
        val period = CommandPeriod.of(call.arg("range")) ?: CommandPeriod.DAY
        val (from, to) = period.range(clock)
        val d = when (val r = diagnoser.diagnose(topic?.commands.orEmpty(), from, to, latest = call.arg("which") == LATEST, ref = call.arg("ref"))) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        val what = topic?.title ?: "控车"
        val covered = "查的是 ${time(from)} 到 ${time(minOf(to, d.checkedAt))}（手机所在时区）"
        return when (d.outcome) {
            DiagnosisOutcome.LOST -> told(LOST, listOf("刚才失败了吗", "打开用车记录"))
            DiagnosisOutcome.NO_PERMISSION -> told("车主没有授权你查看这辆车的用车记录，所以查不到原因。需要的话请车主在授权里打开。")
            DiagnosisOutcome.QUERY_FAILED -> told("用车记录没有查到结果，可能是网络问题，不代表没有记录。稍后再问我一次。", listOf("为什么${what}没成功".takeIf { topic != null } ?: "刚才失败了吗"))
            DiagnosisOutcome.NO_RECORD -> told(
                "${period.title}没有查到在 App 里${what}的记录。你是在 App 里点的，还是走近车、用钥匙开的？$covered。",
                listOf("昨天${what}为什么没成功", "走近车为什么打不开").take(if (topic == CommandTopic.UNLOCK) 2 else 1),
            )
            else -> card(d, topic, period, covered)
        }
    }

    /** 没有查到记录，只有一句结论 */
    private fun told(text: String, suggestions: List<String> = emptyList()) = AssistantReply.Text(text, suggestions, data = buildJsonObject { put(QueryOutput.NOTE, text) })

    private fun card(d: Diagnosis, topic: CommandTopic?, period: CommandPeriod, covered: String): AssistantReply {
        val summary = summary(d)
        val gaps = buildList {
            if (DiagnosisGap.RECORDS_FAILED in d.gaps) add("用车记录没有查到，下面只有这部手机发出的操作")
            if (DiagnosisGap.RECORDS_INCOMPLETE in d.gaps) add("记录太多，没有查全")
            d.deniedNow?.takeIf { d.subject?.result != CommandResult.SUCCEEDED }?.let { add("另外，你现在的授权不能控车。这是现在的情况，不一定是当时的原因") }
            if (d.evidence.any { it.maybeSame }) add("标了「可能是同一次」的，只是时间接近，没有编号能对上")
        }
        val data = buildJsonObject {
            put(QueryOutput.NOTE, summary)
            d.subject?.let { s ->
                put("command", label(s.command))
                put("result", word(s.result))
                put("minutes_ago", ago(s.at, d))
                put("cause_known", s.cause != null)
                s.cause?.let { put("cause", cause(it)) }
                // 下面两项不在登记的字段里，不会交给大模型
                safe(s.detail).takeIf { it.isNotEmpty() }?.let { put("detail", it) }
            }
            put("covered", covered)
            putJsonArray("events") {
                d.evidence.forEach { e ->
                    addJsonObject {
                        put("command", label(e.command))
                        put("result", word(e.result))
                        put("source", source(e))
                        put("minutes_ago", ago(e.at, d))
                        put("line", listOf("${label(e.command)}：${word(e.result)}", source(e), safe(e.operator)).filter { it.isNotEmpty() }.joinToString(" · "))
                        put("time", time(e.at))
                        put("state", if (e.result == CommandResult.RUNNING) "current" else if (e.result == CommandResult.SUCCEEDED) "done" else "pending")
                    }
                }
            }
            putJsonArray("gaps") { gaps.forEach { add(it) } }
        }
        return AssistantReply.Card(summary, KEY, data, dsl(d, topic, period, gaps.size))
    }

    /** 结果和原因分开说。原因没有核实的一律说「不能确定」 */
    private fun summary(d: Diagnosis): String {
        if (d.outcome == DiagnosisOutcome.SEVERAL) return "这段时间有不止一次${d.evidence.map { label(it.command) }.distinct().singleOrNull() ?: "控车"}，我不确定你问的是哪一次，选一下。"
        val s = d.subject!!
        val what = if (s.trace != null) "${agoText(s.at, d)}在这部手机上的「${label(s.command)}」" else "用车记录显示，${agoText(s.at, d)}的「${label(s.command)}」"
        if (d.outcome == DiagnosisOutcome.CONFLICT) return "$what，手机上的结果是${word(s.result)}，但用车记录里时间接近的一次结果相反。不能确定是不是同一次，先看看车门、空调现在的状态。"
        if (d.outcome == DiagnosisOutcome.REVERSED) {
            val later = d.against!!
            return "${what}成功了，${agoText(later.at, d)}又${label(later.command)}了。现在是什么状态要看最新车况。"
        }
        return when (s.result) {
            CommandResult.SUCCEEDED -> if (d.gaps.isNotEmpty()) "${what}成功了。用车记录没有查全，之后有没有相反的操作无法确认，现在的状态要看最新车况。" else "${what}是成功的，没有查到失败。如果车没有反应，先看看车况。"
            CommandResult.FAILED -> "${what}失败了。" + (s.cause?.let { "原因是${cause(it)}。" } ?: "没有能核实的原因，具体为什么还不能确定。")
            CommandResult.NOT_RECEIVED -> "${what}没有送到服务端，车没有执行。为什么没送到还不能确定。"
            CommandResult.UNCONFIRMED -> "${what}还没有结果，车可能已经执行了，也可能没有。先看看车现在的状态，不要急着重复操作。"
            CommandResult.RUNNING -> "${what}还在执行，等一下再看结果。"
        }
    }

    private fun dsl(d: Diagnosis, topic: CommandTopic?, period: CommandPeriod, gaps: Int): String {
        val s = d.subject
        val aboutArg = topic?.let { """"about":"${it.id}",""" }.orEmpty()
        val parts = buildList {
            if (s != null) add("""{"type":"StatusBadge","props":{"level":"${if (s.result == CommandResult.SUCCEEDED) "normal" else "warning"}","text":"{{$KEY.command}}：{{$KEY.result}}"}}""")
            if (d.outcome == DiagnosisOutcome.SEVERAL) d.evidence.forEachIndexed { i, e ->
                add("""{"type":"Button","props":{"label":"{{$KEY.events[$i].time}} {{$KEY.events[$i].command}} {{$KEY.events[$i].result}}","style":"secondary"},"action":{"tool":"command_diagnose","args":{$aboutArg"range":"${period.id}","ref":"${e.ref}"}}}""")
            }
            else add("""{"type":"Timeline","props":{"source":"${'$'}ref:$KEY.events","text":"${'$'}ref:item.line","time":"${'$'}ref:item.time","state":"${'$'}ref:item.state"}}""")
            if (s != null && safe(s.detail).isNotEmpty()) add(caption("系统返回的说明（未核实）：{{$KEY.detail}}"))
            repeat(gaps) { add(caption("{{$KEY.gaps[$it]}}")) }
            add(caption("{{$KEY.covered}}"))
            val actions = buildList {
                if (s?.trace != null && s.result == CommandResult.UNCONFIRMED) add(button("再查一次结果", "command_result", """"ref":"${s.ref}""""))
                add(button("看看车况", "vehicle_status", ""))
                add(button("用车记录", "command_records", ""))
                if (s != null && s.result != CommandResult.SUCCEEDED && s.result != CommandResult.RUNNING) add(button("联系支持", "command_support", """$aboutArg"ref":"${s.ref}""""))
            }
            add("""{"type":"ActionGroup","children":[${actions.joinToString(",")}]}""")
        }
        return """{"type":"Column","children":[${parts.joinToString(",")}]}"""
    }

    private fun caption(text: String) = """{"type":"Text","props":{"text":"$text","style":"caption"}}"""

    private fun button(label: String, tool: String, args: String) = """{"type":"Button","props":{"label":"$label","style":"secondary"},"action":{"tool":"$tool","args":{$args}}}"""

    private suspend fun recheck(ref: String?): AssistantReply {
        val trace = when (val r = diagnoser.recheck(ref ?: return AssistantReply.Text("先问我「刚才失败了吗」，再从里面选一次"))) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value ?: return AssistantReply.Text(LOST, listOf("刚才失败了吗", "打开用车记录"))
        }
        val what = "${time(trace.at)} 的${label(trace.command)}"
        return when (trace.result) {
            CommandResult.UNCONFIRMED, CommandResult.RUNNING -> AssistantReply.Text("${what}还是没有结果，只是查询，没有重新发。先看看车现在的状态。", listOf("看看车况"))
            CommandResult.SUCCEEDED -> AssistantReply.Text("查到了：${what}成功了。", listOf("看看车况"))
            CommandResult.FAILED, CommandResult.NOT_RECEIVED -> AssistantReply.Text("查到了：${what}${if (trace.result == CommandResult.FAILED) "失败了" else "没有送到，车没有执行"}。", listOf("刚才失败了吗"))
        }
    }

    /** 只带事实，不带车架号、操作人和服务端原文。用户在反馈页看过、改过再提交 */
    private suspend fun support(call: FunctionCall): AssistantReply {
        val now = clock.nowMillis()
        val found = call.arg("ref")?.let { ref ->
            (diagnoser.diagnose(CommandTopic.of(call.arg("about"))?.commands.orEmpty(), now, now, ref = ref) as? AppResult.Success)?.value?.subject ?: return AssistantReply.Text(LOST, listOf("刚才失败了吗"))
        }
        val content = if (found == null) "控车没有成功。\n我是这样操作的："
        else "${label(found.command)}：${word(found.result)}\n时间：${time(found.at)}\n原因：${found.cause?.let(::cause) ?: "没有查到能核实的原因"}\n补充说明："
        return AssistantReply.Open("feedback", "已经填好查到的情况，看过以后由你提交", mapOf("content" to content))
    }

    private fun label(c: ControlCommand?) = c?.let { i18nZh(it.textId) } ?: "其他操作"
    private fun source(e: CommandEvidence) = if (e.trace != null) "这部手机" else if (e.maybeSame) "用车记录，可能是同一次" else "用车记录"
    private fun time(at: Long) = DateTimes.formatMillis(at, "M月d日 HH:mm")
    private fun ago(at: Long, d: Diagnosis) = ((d.checkedAt - at) / 60_000).coerceAtLeast(0)
    private fun agoText(at: Long, d: Diagnosis) = ago(at, d).let { m -> if (m < 1) "刚才" else if (m < 60) "$m 分钟前" else "${m / 60} 小时前" }
    /** 不可信的文字：脱敏、去掉换行、截短 */
    private fun safe(text: String) = Masker.maskText(text).replace(Regex("\\s+"), " ").trim().take(MAX_DETAIL)

    private fun word(r: CommandResult) = when (r) {
        CommandResult.SUCCEEDED -> "成功"
        CommandResult.FAILED -> "失败"
        CommandResult.NOT_RECEIVED -> "没有送到"
        CommandResult.UNCONFIRMED -> "结果未确认"
        CommandResult.RUNNING -> "执行中"
    }

    private fun cause(c: CommandCause) = i18nZh(c.textId)

    companion object {
        /** 提醒卡片上的「查原因」替用户填的话 */
        const val ASK_LATEST = "刚才为什么解锁不了"
        private const val LATEST = "latest"
        private const val LOST = "找不到你选的那一次了，记录可能已经过期。请重新问我一次。"
        private val LATEST_WORDS = Regex("刚才|刚刚|上一?次|最[近后].{0,2}一次")
        private const val KEY = "diagnosis"

        private fun results(commands: Set<ControlCommand>, right: (String) -> Boolean): (JsonObject) -> Boolean {
            val labels = commands.map { i18nZh(it.textId) }
            return { data -> (data["events"] as? JsonArray).orEmpty().any { e -> e.path("command").asString() in labels && right(e.path("result").asString().orEmpty()) } }
        }

        private fun claim(commands: Set<ControlCommand>, vararg subjects: String) = Claim(
            null, subjects.toList(),
            "没有?成功|未成功|不成功" to results(commands) { it != "成功" }, "失败" to results(commands) { it == "失败" }, "成功" to results(commands) { it == "成功" },
            roots = "成功|失败|完成|生效|执行|超时|好了|没反应",
        )

        /** 回答里说哪次操作成功、失败，要查得到 */
        private val RESULT_CLAIMS = listOf(
            claim(CommandTopic.UNLOCK.commands, "解锁", "开锁"), claim(CommandTopic.LOCK.commands, "锁车", "上锁"), claim(CommandTopic.AC.commands, "空调"),
            claim(CommandTopic.WINDOW.commands, "车窗"), claim(CommandTopic.TRUNK.commands, "后备箱", "尾门"), claim(ControlCommand.entries.toSet(), "控车", "操作", "指令"),
            // 说了结果以后再说原因：核实过的才行
            Claim("cause", emptyList(), roots = "", implied = "(?:原因|问题)(?:就|应该)?(?:是|在于|出在)|(?:是)?(?:因为|由于)|导致|所致|造成", words = listOf("原因", "因为", "由于", "导致", "所致", "造成", "问题")),
        )
        private const val NEAR = "near"
        private const val MAX_DETAIL = 60
        private val OWNER = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)
        private val NEAR_WORDS = Regex("走近|靠近|走到|钥匙|蓝牙|感应|贴")
        /** 没说是什么操作，但问的是刚做的事 */
        private val JUST_NOW = Regex("^(?:刚才|刚刚|上次|上一次)(?:的?操作|是不是)?(?:失败|成功|没成功|没反应|怎么回事)")
        /** 问的是有没有做成。「为什么空调不制冷」问的是车本身，不归这里 */
        private val NOT_DONE = Regex("[解锁开关打][不没]|没(?:有)?(?:反应|成功|打开|关上|锁上|解锁|开|关|锁)|还没|失败|成功|怎么回事|原因")
        private val NOT_CAR = Regex("充电桩|页面|网页|消息|通知|订单|快递|账号|手机锁|屏幕")
    }
}

/** 用户问的是哪种操作 */
private enum class CommandTopic(val id: String, val title: String, private val words: Regex, val commands: Set<ControlCommand>) {
    AC("ac", "开关空调", Regex("空调"), setOf(ControlCommand.AC_ON, ControlCommand.AC_OFF)),
    WINDOW("window", "开关车窗", Regex("车窗|开窗|关窗"), setOf(ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE)),
    TRUNK("trunk", "开关后备箱", Regex("后备箱|尾门"), setOf(ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE)),
    UNLOCK("unlock", "解锁", Regex("解锁|解不|开锁|开车门|(?:车|门|锁).{0,6}[打开]不开|^[^，。]{0,6}打不开(?:了|车)?$"), setOf(ControlCommand.UNLOCK)),
    LOCK("lock", "锁车", Regex("锁车|上锁|锁上|锁不|没锁|车门.{0,4}锁"), setOf(ControlCommand.LOCK));

    companion object {
        fun find(said: String): CommandTopic? = entries.firstOrNull { it.words.containsMatchIn(said) }
        fun of(id: String?): CommandTopic? = entries.firstOrNull { it.id == id }
    }
}

/** 查哪段时间，按手机所在时区 */
private enum class CommandPeriod(val id: String, val title: String, private val words: Regex) {
    RECENT("recent", "最近半小时", Regex("刚才|刚刚|现在")), YESTERDAY("yesterday", "昨天", Regex("昨天|昨晚")), DAY("day", "近 24 小时", Regex("今天|今早"));

    fun range(clock: AppClock): Pair<Long, Long> {
        val now = clock.nowMillis()
        // 服务端的时间可能比手机快一点
        return when (this) {
            RECENT -> now - RECENT_MS to now + AHEAD_MS
            DAY -> now - DAY_MS to now + AHEAD_MS
            YESTERDAY -> DateTimes.startOfDay(clock.now()).toEpochMilliseconds().let { DateTimes.startOfDay(DateTimes.fromMillis(it - 1)).toEpochMilliseconds() to it - 1 }
        }
    }

    companion object {
        private const val RECENT_MS = 30 * 60_000L
        private const val DAY_MS = 24 * 3_600_000L
        private const val AHEAD_MS = 2 * 60_000L
        fun find(said: String): CommandPeriod? = entries.firstOrNull { it.words.containsMatchIn(said) }
        fun of(id: String?): CommandPeriod? = entries.firstOrNull { it.id == id }
    }
}
