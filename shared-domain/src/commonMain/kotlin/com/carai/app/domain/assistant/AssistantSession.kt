package com.carai.app.domain.assistant

import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.time.AppClock
import com.carai.app.domain.assistant.answer.AnswerChange
import com.carai.app.domain.assistant.answer.AnswerState
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.assistant.answer.withId
import com.carai.app.domain.assistant.understand.Inquiry
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.assistant.understand.Presentation
import com.carai.app.domain.assistant.understand.SpokenDelay
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.verify.Approval
import com.carai.app.domain.verify.Approver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 回答来自哪里，显示在气泡下方 */
enum class AnswerSource { LOCAL, CLOUD }

enum class ConfirmState { WAITING, RUNNING, DONE, FAILED, CANCELLED }

sealed interface AssistantMessage {
    val id: Int

    data class User(override val id: Int, val text: String) : AssistantMessage
    /** [doing] 正在做什么，没有就只显示等待动画 */
    data class Thinking(override val id: Int, val doing: String = "") : AssistantMessage
    data class Reply(override val id: Int, val text: String, val suggestions: List<String> = emptyList(), val source: AnswerSource? = null, val failed: Boolean = false) : AssistantMessage
    /** 大模型的回答：按顺序排列的几块。[done] 之前还会变；[AssistantMessage.blocks] 让旧的 [Reply]、[Card] 也能按块显示 */
    data class Answer(
        override val id: Int, val blocks: List<MessageBlock>, val done: Boolean = false, val stopped: Boolean = false, val source: AnswerSource = AnswerSource.CLOUD,
        /** 上次对话里的回答是什么时候的：数据是当时的，按钮已经去掉。这次的回答为 null */
        val pastAt: Long? = null,
    ) : AssistantMessage {
        /** 有一块没显示出来，可以只补它，见 [AssistantSession.retry] */
        val canRetry: Boolean get() = done && !stopped && blocks.any { it is MessageBlock.Broken && it.retry }
    }
    data class Card(override val id: Int, val text: String, val node: UiNode, val data: DataContext, val source: AnswerSource) : AssistantMessage
    /** 高风险操作的确认卡片。[target] 是用户看到卡片时要操作的对象 */
    data class Confirm(
        override val id: Int, val title: String, val call: FunctionCall, val target: Any, val createdAt: Long,
        val state: ConfirmState = ConfirmState.WAITING, val result: String = "", val warning: String = "",
    ) : AssistantMessage
}

/** 会话需要 App 提供的能力 */
interface AssistantHost {
    /** 检查前置条件，不满足时打开登录 / 协议 / 绑车页并返回 false */
    fun ensure(requires: Set<RouteRequirement>): Boolean
    /** 打开页面；页面不存在或被拦截时返回 false */
    fun open(page: String, params: Map<String, String>): Boolean
    /** 验证指纹 / 面容，得到对 [target] 的同意，见 [Approver] */
    suspend fun approve(target: Any, reason: String): AppResult<Approval>
}

/**
 * 一次助手会话：本地识别 → 云端兜底 → 校验 → 确认 → 执行。
 *
 * 不管调用来自本地模型、大模型还是卡片按钮，都从 [invoke] 进入，规则只有一套：
 * 参数清洗 → 前置条件 → 高风险先确认再验证身份 → 执行。
 */
class AssistantSession(
    private val registry: AssistantRegistry,
    private val local: LocalUnderstanding,
    private val cloud: () -> CloudAgent?,
    private val host: AssistantHost,
    private val clock: AppClock,
    private val habits: AssistantHabits? = null,
    private val history: AssistantHistory? = null,
    private val owners: AssistantOwners = AssistantOwners(),
    private val components: ComponentRegistry = ComponentRegistry.default(),
) {
    private val log = Logger("Assistant")
    private val _messages = MutableStateFlow<List<AssistantMessage>>(emptyList())
    val messages: StateFlow<List<AssistantMessage>> = _messages.asStateFlow()

    private val _busy = MutableStateFlow(false)
    /** 正在处理上一句；此时不接受新输入 */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var nextId = 1

    /** 刚问过用户、等着回答的问题 */
    private var asked: Question? = null

    /** 上一句话改掉的设置怎么改回去；同一句里改了几处就有几个 */
    private var undo: List<suspend () -> AssistantReply> = emptyList()
    private var undoTurn = 0

    /** 上一句没听懂或听错的原话；用户愿意时可以反馈 */
    private var missed: String? = null
    private var turn = 0

    /** 这一轮用户在问原因或结果：只能查询，见 [Inquiry] */
    private var readOnly = false

    /** 正在处理的这一句；[stopped]：是用户按了停止，不是离开了页面 */
    private var running: Job? = null
    private var stopped = false

    private var owner = owners.now()
    /** 问过的大模型，里面有对话和查到的数据。关掉云端以后也要能清掉 */
    private var agent: CloudAgent? = null
    /** 哪个回答是哪句话问出来的，和它用到的数据，重试时用 */
    private val questions = HashMap<Int, Pair<String, Set<String>>>()
    private val firstLive: Int

    init {
        _messages.value = history?.load { nextId++ }.orEmpty()
        firstLive = nextId
        greet()
    }

    /** 清空对话，连同存下来的历史 */
    fun clear() {
        if (!_busy.value) reset()
    }

    private fun reset() {
        _messages.value = emptyList()
        asked = null
        undo = emptyList()
        missed = null
        questions.clear()
        agent?.clear()
        history?.clear(owner)
        greet()
    }

    /** 停止回答。已经发给车的指令收不回来，结果仍然以爱车页和用车记录为准 */
    fun stop() {
        stopped = true
        running?.cancel()
    }

    /** 页面打开期间一直运行：换了账号、换了车、授权变了，马上停下并清空，旧数据不留在屏幕上 */
    suspend fun follow() = owners.changes.collect { checkOwner() }

    private fun checkOwner() {
        val now = owners.now()
        if (owner.leftFor(now)) {
            running?.cancel()
            reset()
        }
        owner = now
    }

    private fun greet() {
        add { AssistantMessage.Reply(it, "你好，想做什么直接告诉我，比如开空调、找充电站、发动态。", starters()) }
    }

    /** 开场的快捷按钮：这个人常用的在前，不够的用默认的补齐 */
    private fun starters(): List<String> {
        val own = habits?.frequent().orEmpty().filter { n -> n != AppSkill.HELP && registry[n]?.params?.none { it.required } == true }.take(MAX_OWN)
        return (own + STARTERS).distinct().take(STARTERS.size).mapNotNull { registry[it]?.suggestion }
    }

    /** 处理用户的一句话。空白或上一句还没处理完时忽略 */
    suspend fun send(text: String) {
        val input = text.trim().take(MAX_INPUT)
        if (input.isEmpty()) return
        exclusive {
            add { AssistantMessage.User(it, input) }
            val question = asked.also { asked = null }
            val wrong = missed.also { missed = null }
            if (registry.clean(input) in UNDO) return@exclusive undoLast()
            if (wrong != null && registry.clean(input) == REPORT) {
                invoke(FunctionCall(FEEDBACK, mapOf("content" to "希望助手能听懂：「$wrong」\n我想做的是：")), RESUME, AnswerSource.LOCAL)
                return@exclusive
            }
            val plan = local.understand(input)
            readOnly = plan is LocalPlan.Inquire || (plan as? LocalPlan.Run)?.readOnly == true
            if (question != null && !readOnly && answer(question, input, isCommand = plan is LocalPlan.Run || plan is LocalPlan.Declined)) return@exclusive
            when (plan) {
                is LocalPlan.Run -> if (composed(plan, input)) askCloud(input) { run(plan, input) } else run(plan, input)
                is LocalPlan.Unsure -> askCloud(input) { suggest(plan.call, plan.problem, input) }
                is LocalPlan.Declined -> say("好的，先不${registry[plan.function]?.title}")
                LocalPlan.Inquire -> askCloud(input) { say("我只帮你查原因，没有执行任何操作。这个原因我现在查不到，可以先看看车况，或把情况反馈给我们。", listOfNotNull(registry["vehicle_status"]?.suggestion) + reportable(input)) }
                LocalPlan.NotFound -> askCloud(input) { unknown(input) }
            }
        }
    }

    private suspend fun run(plan: LocalPlan.Run, input: String) {
        log.i("local: ${plan.calls.joinToString { it.name }} confidence=${plan.confidence}")
        for (c in plan.calls) if (!invoke(c, input, AnswerSource.LOCAL)) break
    }

    /**
     * 本地只会显示默认卡片。用户要总结、对比、换样式，或一次问了几样，有云端就交给云端组织。
     * 小模型猜出来的（把握不到 1）不管是什么都交给云端：「总结一下这周，再给点建议」会被它听成意见反馈
     */
    private fun composed(plan: LocalPlan.Run, input: String): Boolean {
        // 云端不能组合卡片时，本地的默认卡片更好；只要一句话的不受影响
        if (cloud()?.composesCards == false && Presentation.of(input) != Presentation.BRIEF) return false
        val queries = plan.calls.all { registry[it.name]?.risk == FunctionRisk.QUERY }
        return if (Presentation.of(input) != null) queries || plan.confidence < 1f else queries && plan.calls.size > 1
    }

    /** 把 [input] 当作对 [question] 的回答；不像回答时返回 false，按一句新的话处理。明确的新指令优先于补参数 */
    private suspend fun answer(question: Question, input: String, isCommand: Boolean): Boolean {
        val said = registry.clean(input)
        val call = when (question) {
            is Question.Suggested -> when (said) {
                in YES -> question.call
                in NO, in GIVE_UP -> return say("好的，那换个说法告诉我", question.said?.let(::reportable).orEmpty())
                else -> return false
            }
            is Question.Missing -> when {
                isCommand -> return false
                said in GIVE_UP -> return say("好的，有需要再叫我")
                !question.param.isAnswer(said) -> return false
                else -> question.call.copy(args = question.call.args + (question.param.name to said))
            }
        }
        invoke(call, RESUME, AnswerSource.LOCAL)
        return true
    }

    private fun say(text: String, suggestions: List<String> = emptyList()): Boolean {
        add { AssistantMessage.Reply(it, text, suggestions, AnswerSource.LOCAL) }
        return true
    }

    /** 只补 [id] 这个回答里没显示出来的部分。只会查询，不会执行别的 */
    suspend fun retry(id: Int) = exclusive {
        val m = _messages.value.firstOrNull { it.id == id } as? AssistantMessage.Answer ?: return@exclusive
        val (question, used) = questions[id]?.takeIf { m.canRetry } ?: return@exclusive
        val agent = cloud()?.also { agent = it } ?: return@exclusive say("现在用不了大模型，请稍后再试").let { }
        readOnly = true
        val at = m.blocks.indexOfFirst { it is MessageBlock.Broken }
        // 数据过期了、有了新的，就整条重新回答，不能把当时的状态和现在的拼在一起
        val expired = !agent.usable(used)
        val before = if (expired) emptyList() else m.blocks.take(at)
        val after = if (expired) emptyList() else m.blocks.drop(at + 1)
        val turn = turn
        val state = AnswerState(turn)
        fun merged() = before + state.blocks.map { it.withId("r$turn-${it.id}") } + after
        var fixed = false
        try {
            agent.ask(question, turn, readOnly = true, shown = (before + after).takeUnless { expired }) { if (state.accept(it) && state.blocks.isNotEmpty()) update(m.copy(blocks = merged(), done = false)) }
            fixed = state.blocks.isNotEmpty()
            if (fixed) questions[id] = question to if (expired) agent.used else used + agent.used
        } finally {
            update(if (fixed) m.copy(blocks = merged() + broken(state)) else m)
        }
    }

    /** 断在半路时说明一声 */
    private fun broken(state: AnswerState) = listOfNotNull(MessageBlock.Broken("lost-$turn", "网络断了，后面的没有收到").takeIf { state.end is AnswerChange.Failed })

    /** 点击卡片里的按钮。与说出来走同一套校验 */
    suspend fun act(call: FunctionCall, label: String) = exclusive {
        asked = null
        add { AssistantMessage.User(it, label) }
        invoke(call, label, AnswerSource.LOCAL)
        Unit
    }

    suspend fun confirm(id: Int) = exclusive {
        val m = waiting(id) ?: return@exclusive
        // 放久了车可能已经不在眼前，误触会有风险
        if (clock.nowMillis() - m.createdAt > CONFIRM_TTL_MS) return@exclusive update(m.copy(state = ConfirmState.CANCELLED, result = "已过期，需要的话请再说一次"))
        val f = registry[m.call.name] ?: return@exclusive
        update(m.copy(state = ConfirmState.RUNNING))
        try {
            // 等待期间可能退出了登录或换了车，执行前再查一次
            if (!host.ensure(f.requires)) return@exclusive update(m)
            if (f.targetOf(m.call).getOrNull() != m.target) return@exclusive update(m.copy(state = ConfirmState.CANCELLED, result = "车辆或账号变了，需要的话请再说一次"))
            val approval = when (val r = host.approve(m.target, "验证身份以${f.title}")) {
                is AppResult.Failure ->
                    return@exclusive update(if (r.error is AppError.Cancelled) m else m.copy(state = ConfirmState.FAILED, result = r.error.userMessage))
                is AppResult.Success -> r.value
            }
            val reply = run(f, m.call.copy(approval = approval))
            update(m.copy(state = if (reply is AssistantReply.Failed) ConfirmState.FAILED else ConfirmState.DONE, result = reply.text))
        } catch (e: CancellationException) {
            // 页面退出：指令可能已经发出，不能显示成「未执行」
            update(m.copy(state = ConfirmState.FAILED, result = "已中断，请在爱车页查看结果"))
            throw e
        }
    }

    fun cancel(id: Int) {
        waiting(id)?.let { update(it.copy(state = ConfirmState.CANCELLED, result = "已取消")) }
    }

    /** [said] 是条件不满足时给用户的「再来一次」。返回 false 表示没有执行，后面的动作也不要继续 */
    private suspend fun invoke(raw: FunctionCall, said: String, source: AnswerSource): Boolean {
        val f = registry[raw.name] ?: return unknown(said).let { false }
        if (readOnly && f.risk != FunctionRisk.QUERY) return say("你在问原因，我没有执行「${f.title}」。需要的话请单独说一次。").let { false }
        val call = registry.sanitize(raw)
        if (call == null) {
            val missing = f.params.first { p -> p.required && raw.arg(p.name).let { it == null || (p.options.isNotEmpty() && it !in p.options) } }
            asked = Question.Missing(raw, missing)
            add { AssistantMessage.Reply(it, missing.ask, missing.replies, source) }
            return false
        }
        f.problem(call)?.let { reason ->
            add { AssistantMessage.Reply(it, reason, source = source, failed = true) }
            return false
        }
        if (f.immediate && SpokenDelay.mentioned(said)) return askNow(f, call, source)
        if (!host.ensure(f.requires)) {
            asked = Question.Suggested(call)
            add { AssistantMessage.Reply(it, "「${f.title}」需要先完成页面上的步骤，好了以后点下面继续。", listOf(said)) }
            return false
        }
        if (f.risk == FunctionRisk.HIGH) {
            val target = when (val r = f.targetOf(call)) {
                is AppResult.Failure -> {
                    add { AssistantMessage.Reply(it, "${f.title}失败：${r.error.userMessage}", source = source, failed = true) }
                    return false
                }
                is AppResult.Success -> r.value
            }
            remember(null)
            add { AssistantMessage.Confirm(it, f.title, call, target, clock.nowMillis(), warning = f.warning.orEmpty()) }
            return true
        }
        val startedAt = clock.nowMillis()
        val reply = try {
            thinking { run(f, call) }
        } catch (e: CancellationException) {
            if (stopped && f.risk != FunctionRisk.QUERY) say("已经停止等待。「${f.title}」可能已经发出，收不回来，结果以页面上的为准。")
            throw e
        }
        cloud()?.also { agent = it }?.observe(f, call, reply, startedAt)
        if (f.risk != FunctionRisk.QUERY) remember((reply as? AssistantReply.Text)?.undo)
        show(reply, source)
        return reply !is AssistantReply.Failed
    }

    private suspend fun run(f: AssistantFunction, call: FunctionCall): AssistantReply =
        guarded(f.name) { f.execute(call) }.also { if (it !is AssistantReply.Failed) habits?.record(f.name) }

    private suspend fun guarded(name: String, action: suspend () -> AssistantReply): AssistantReply = try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        log.e("function $name failed", e)
        AssistantReply.Failed("出了点问题，请稍后再试")
    }

    /** 「撤销」只管最近一句话做的事；查询不影响 */
    private fun remember(action: (suspend () -> AssistantReply)?) {
        if (undoTurn != turn) undo = emptyList()
        undoTurn = turn
        if (action != null) undo = undo + action
    }

    private suspend fun undoLast() {
        val actions = undo.reversed().also { undo = emptyList() }
        if (actions.isEmpty()) { say("没有可以撤销的操作"); return }
        for (a in actions) show(thinking { guarded("undo", a) }, AnswerSource.LOCAL)
    }

    private fun show(reply: AssistantReply, source: AnswerSource) {
        when (reply) {
            is AssistantReply.Text -> add { AssistantMessage.Reply(it, reply.text, reply.suggestions + listOfNotNull(UNDO.first().takeIf { reply.undo != null }), source) }
            is AssistantReply.Failed -> add { AssistantMessage.Reply(it, reply.text, source = source, failed = true) }
            is AssistantReply.Open -> {
                add { AssistantMessage.Reply(it, reply.text, source = source) }
                if (!host.open(reply.page, reply.params)) add { AssistantMessage.Reply(it, "这个页面打不开", failed = true) }
            }
            is AssistantReply.Card -> {
                val node = DslParser(components, registry.toToolRegistry(readOnly)).parse(reply.dsl).root
                if (node == null) add { AssistantMessage.Reply(it, reply.text, source = source) }
                else add { AssistantMessage.Card(it, reply.text, node, DataContext().with(reply.dataKey, reply.data), source) }
            }
        }
    }

    private suspend fun askCloud(input: String, otherwise: suspend () -> Unit) {
        val agent = cloud()?.also { agent = it } ?: return otherwise()
        // 「思考中」原地变成回答，边生成边显示；没有得到回答就收起来
        val id = add { AssistantMessage.Thinking(it) }
        val state = AnswerState(turn)
        val result = try {
            agent.ask(input, turn, readOnly, brief = Presentation.of(input) == Presentation.BRIEF) { e ->
                if (state.accept(e)) update(if (state.blocks.isEmpty()) AssistantMessage.Thinking(id, state.doing) else AssistantMessage.Answer(id, state.blocks))
            }
        } catch (e: CancellationException) {
            if (state.blocks.isEmpty()) remove(id) else update(AssistantMessage.Answer(id, state.blocks, done = true, stopped = true))
            throw e
        }
        when {
            result is CloudResult.Act -> { remove(id); for (c in result.calls) if (!invoke(c, input, AnswerSource.CLOUD)) break }
            result is CloudResult.Failed && state.blocks.isEmpty() -> { log.w("cloud: ${result.message.take(200)}"); remove(id); otherwise() }
            else -> {
                questions[id] = input to agent.used
                val blocks = state.blocks + broken(state)
                update(AssistantMessage.Answer(id, blocks.ifEmpty { listOf(MessageBlock.Text("empty", "我没想好怎么回答，换个说法试试")) }, done = true))
            }
        }
    }

    /** 说的是以后做，但这个功能只能马上做：说清楚，问要不要现在做 */
    private fun askNow(f: AssistantFunction, call: FunctionCall, source: AnswerSource): Boolean {
        asked = Question.Suggested(call)
        add { AssistantMessage.Reply(it, "「${f.title}」还不能定时，只能马上执行。现在就做吗？", listOf("是的"), source) }
        return false
    }

    private fun suggest(call: FunctionCall, problem: String?, said: String) {
        val f = registry[call.name] ?: return unknown(said)
        if (f.immediate && problem == null && SpokenDelay.mentioned(said)) { registry.sanitize(call)?.let { askNow(f, it, AnswerSource.LOCAL); return } }
        // 不合理的参数不带进去；缺必填参数时，用户答「是」之后会接着问
        val guess = (if (problem == null) registry.sanitize(call) else null) ?: FunctionCall(f.name)
        asked = Question.Suggested(guess, said)
        val detail = guess.args.values.joinToString("、").let { if (it.isEmpty()) "" else "：" + it.take(MAX_DETAIL) }
        // 示例里带着别的参数时不能当快捷回复，会改错对象
        val reply = if (guess.args.isEmpty() && f.params.none { it.required }) f.examples.first() else "是的"
        add { AssistantMessage.Reply(it, problem?.let { p -> "$p。" }.orEmpty() + "你是想「${f.title}$detail」吗？", listOf(reply), AnswerSource.LOCAL) }
    }

    private fun unknown(said: String) {
        val report = reportable(said)
        say("这个我还不会。你可以试试：", STARTERS.filter { it != FEEDBACK || report.isEmpty() }.mapNotNull { n -> registry[n]?.examples?.first() } + report)
    }

    /** 记下没听懂的 [said]，返回「反馈这句话」按钮。只有用户点了、在反馈页自己提交，才会发出去 */
    private fun reportable(said: String): List<String> {
        if (said == RESUME || registry[FEEDBACK] == null) return emptyList()
        missed = said
        return listOf(REPORT)
    }

    private suspend fun <T> thinking(block: suspend () -> T): T {
        val id = add { AssistantMessage.Thinking(it) }
        try { return block() } finally { remove(id) }
    }

    private suspend fun exclusive(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        readOnly = false
        stopped = false
        turn++
        try {
            checkOwner()
            coroutineScope {
                val watch = launch(start = CoroutineStart.UNDISPATCHED) { follow() }
                // 单独一个任务：停止时只停它，页面不受影响
                val job = launch(start = CoroutineStart.UNDISPATCHED) { block() }
                running = job
                job.join()
                watch.cancel()
            }
            if (stopped && _messages.value.last() is AssistantMessage.User) say("已停止")
        } finally {
            running = null
            _busy.value = false
            // 不属于这个账号和车了就不存
            if (!owner.leftFor(owners.now())) history?.save(_messages.value.filter { it.id >= firstLive }, owner)
        }
    }

    private fun waiting(id: Int) = _messages.value.firstOrNull { it.id == id }.let { it as? AssistantMessage.Confirm }?.takeIf { it.state == ConfirmState.WAITING }

    private fun add(build: (Int) -> AssistantMessage): Int {
        val id = nextId++
        _messages.value = (_messages.value + build(id)).takeLast(MAX_MESSAGES)
        return id
    }

    private fun remove(id: Int) { _messages.value = _messages.value.filter { it.id != id } }

    private fun update(m: AssistantMessage) { _messages.value = _messages.value.map { if (it.id == m.id) m else it } }

    private sealed interface Question {
        /** 缺一个必填参数 */
        data class Missing(val call: FunctionCall, val param: FunctionParam) : Question
        /** 「你是想 xx 吗？」[said] 是没把握的原话，答「不是」时可以反馈 */
        data class Suggested(val call: FunctionCall, val said: String? = null) : Question
    }

    private companion object {
        /** 补完登录等条件后接着做刚才那件事 */
        const val RESUME = "继续"
        val YES = setOf("是", "是的", "对", "对的", "嗯", "好", "好的", "可以", "没错", "确定", RESUME)
        val NO = setOf("不是", "不对", "不", "不要")
        /** 引导语展示哪些功能，没注册的自动跳过 */
        const val REPORT = "反馈这句话"
        const val FEEDBACK = "feedback_create"
        val STARTERS = listOf("vehicle_status", "driving_report", "ac_on", "charging_search", "post_create", "feedback_create")
        val UNDO = listOf("撤销", "撤回", "撤销刚才的", "撤销刚才的操作", "改回来", "改回去", "恢复原样")
        val GIVE_UP = setOf("算了", "不用了", "不要了", "取消", "没事了", "没事")
        const val MAX_DETAIL = 20
        const val MAX_OWN = 4
        const val MAX_INPUT = 500
        const val MAX_MESSAGES = 200
        const val CONFIRM_TTL_MS = 2 * 60_000L
    }
}
