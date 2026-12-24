package com.carai.app.domain.assistant

import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.time.AppClock
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.dsl.UiNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 回答来自哪里，显示在气泡下方 */
enum class AnswerSource { LOCAL, CLOUD }

enum class ConfirmState { WAITING, RUNNING, DONE, FAILED, CANCELLED }

sealed interface AssistantMessage {
    val id: Int

    data class User(override val id: Int, val text: String) : AssistantMessage
    data class Thinking(override val id: Int) : AssistantMessage
    data class Reply(override val id: Int, val text: String, val suggestions: List<String> = emptyList(), val source: AnswerSource? = null, val failed: Boolean = false) : AssistantMessage
    data class Card(override val id: Int, val text: String, val node: UiNode, val data: DataContext, val source: AnswerSource) : AssistantMessage
    /** 高风险操作的确认卡片 */
    data class Confirm(
        override val id: Int, val title: String, val call: FunctionCall, val createdAt: Long,
        val state: ConfirmState = ConfirmState.WAITING, val result: String = "",
    ) : AssistantMessage
}

/** 会话需要 App 提供的能力 */
interface AssistantHost {
    /** 检查前置条件，不满足时打开登录 / 协议 / 绑车页并返回 false */
    fun ensure(requires: Set<RouteRequirement>): Boolean
    /** 打开页面；页面不存在或被拦截时返回 false */
    fun open(page: String, params: Map<String, String>): Boolean
    /** 验证指纹 / 面容。设备没有录入时返回成功（确认卡片本身就是一次确认） */
    suspend fun authenticate(reason: String): AppResult<Unit>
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
) {
    private val log = Logger("Assistant")
    private val _messages = MutableStateFlow<List<AssistantMessage>>(emptyList())
    val messages: StateFlow<List<AssistantMessage>> = _messages.asStateFlow()

    private val _busy = MutableStateFlow(false)
    /** 正在处理上一句；此时不接受新输入 */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var nextId = 1

    /** 刚反问过的调用，和等用户回答的参数名 */
    private var asked: Pair<FunctionCall, String>? = null

    init { greet() }

    fun clear() {
        if (_busy.value) return
        _messages.value = emptyList()
        asked = null
        cloud()?.clear()
        greet()
    }

    private fun greet() {
        add { AssistantMessage.Reply(it, "你好，想做什么直接告诉我，比如开空调、找充电站、发动态。", STARTERS.mapNotNull { n -> registry[n]?.examples?.first() }) }
    }

    /** 处理用户的一句话。空白或上一句还没处理完时忽略 */
    suspend fun send(text: String) {
        val input = text.trim().take(MAX_INPUT)
        if (input.isEmpty()) return
        exclusive {
            add { AssistantMessage.User(it, input) }
            val question = asked.also { asked = null }
            val plan = local.understand(input)
            // 一句明确的新指令优先；其余的看像不像在回答刚才的问题
            if (question != null && plan !is LocalPlan.Run) {
                val (call, param) = question
                val answer = registry.clean(input)
                if (answer in GIVE_UP) { add { AssistantMessage.Reply(it, "好的，有需要再叫我", source = AnswerSource.LOCAL) }; return@exclusive }
                if (registry[call.name]?.params?.firstOrNull { it.name == param }?.isAnswer?.invoke(answer) == true) {
                    invoke(call.copy(args = call.args + (param to answer)), input, AnswerSource.LOCAL)
                    return@exclusive
                }
            }
            when (plan) {
                is LocalPlan.Run -> {
                    log.i("local: ${plan.calls.joinToString { it.name }} confidence=${plan.confidence}")
                    for (c in plan.calls) if (!invoke(c, input, AnswerSource.LOCAL)) break
                }
                is LocalPlan.Unsure -> askCloud(input) { suggest(plan.call, plan.problem) }
                LocalPlan.NotFound -> askCloud(input) { unknown() }
            }
        }
    }

    /** 点击卡片里的按钮。与说出来走同一套校验 */
    suspend fun act(call: FunctionCall, label: String) = exclusive {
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
            when (val auth = host.authenticate("验证身份以${f.title}")) {
                is AppResult.Failure ->
                    return@exclusive update(if (auth.error is AppError.Cancelled) m else m.copy(state = ConfirmState.FAILED, result = auth.error.userMessage))
                is AppResult.Success -> Unit
            }
            val reply = run(f, m.call)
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

    /** 返回 false 表示没有执行，后面的动作也不要继续 */
    private suspend fun invoke(raw: FunctionCall, said: String, source: AnswerSource): Boolean {
        val f = registry[raw.name] ?: return unknown().let { false }
        val call = registry.sanitize(raw)
        if (call == null) {
            val missing = f.params.first { p -> p.required && raw.arg(p.name).let { it == null || (p.options.isNotEmpty() && it !in p.options) } }
            asked = raw to missing.name
            add { AssistantMessage.Reply(it, missing.ask, source = source) }
            return false
        }
        f.problem(call)?.let { reason ->
            add { AssistantMessage.Reply(it, reason, source = source, failed = true) }
            return false
        }
        if (!host.ensure(f.requires)) {
            add { AssistantMessage.Reply(it, "「${f.title}」需要先完成页面上的步骤，好了以后点下面继续。", listOf(said)) }
            return false
        }
        if (f.risk == FunctionRisk.HIGH) {
            add { AssistantMessage.Confirm(it, f.title, call, clock.nowMillis()) }
            return true
        }
        val reply = thinking { run(f, call) }
        show(reply, source)
        return reply !is AssistantReply.Failed
    }

    private suspend fun run(f: AssistantFunction, call: FunctionCall): AssistantReply = try {
        f.execute(call)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        log.e("function ${f.name} failed", e)
        AssistantReply.Failed("出了点问题，请稍后再试")
    }

    private fun show(reply: AssistantReply, source: AnswerSource) {
        when (reply) {
            is AssistantReply.Text -> add { AssistantMessage.Reply(it, reply.text, reply.suggestions, source) }
            is AssistantReply.Failed -> add { AssistantMessage.Reply(it, reply.text, source = source, failed = true) }
            is AssistantReply.Open -> {
                add { AssistantMessage.Reply(it, reply.text, source = source) }
                if (!host.open(reply.page, reply.params)) add { AssistantMessage.Reply(it, "这个页面打不开", failed = true) }
            }
            is AssistantReply.Card -> {
                val node = DslParser(tools = registry.toToolRegistry()).parse(reply.dsl).root
                if (node == null) add { AssistantMessage.Reply(it, reply.text, source = source) }
                else add { AssistantMessage.Card(it, reply.text, node, DataContext().with(reply.dataKey, reply.data), source) }
            }
        }
    }

    private suspend fun askCloud(input: String, otherwise: () -> Unit) {
        val agent = cloud() ?: return otherwise()
        when (val r = thinking { agent.ask(input) }) {
            is CloudResult.Answer ->
                if (r.card != null) add { AssistantMessage.Card(it, r.text, r.card, r.data, AnswerSource.CLOUD) }
                else add { AssistantMessage.Reply(it, r.text.ifEmpty { "我没想好怎么回答，换个说法试试" }, source = AnswerSource.CLOUD) }
            is CloudResult.Act -> for (c in r.calls) if (!invoke(c, input, AnswerSource.CLOUD)) break
            is CloudResult.Failed -> { log.w("cloud: ${r.message.take(200)}"); otherwise() }
        }
    }

    private fun suggest(call: FunctionCall, problem: String?) {
        val f = registry[call.name] ?: return unknown()
        add { AssistantMessage.Reply(it, problem?.let { p -> "$p。" }.orEmpty() + "你是想「${f.title}」吗？", listOf(f.examples.first()), AnswerSource.LOCAL) }
    }

    private fun unknown() {
        add { AssistantMessage.Reply(it, "这个我还不会。你可以试试：", STARTERS.mapNotNull { n -> registry[n]?.examples?.first() }, AnswerSource.LOCAL) }
    }

    private suspend fun <T> thinking(block: suspend () -> T): T {
        val id = add { AssistantMessage.Thinking(it) }
        try { return block() } finally { _messages.value = _messages.value.filter { it.id != id } }
    }

    private suspend fun exclusive(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        try { block() } finally { _busy.value = false }
    }

    private fun waiting(id: Int) = _messages.value.firstOrNull { it.id == id }.let { it as? AssistantMessage.Confirm }?.takeIf { it.state == ConfirmState.WAITING }

    private fun add(build: (Int) -> AssistantMessage): Int {
        val id = nextId++
        _messages.value = (_messages.value + build(id)).takeLast(MAX_MESSAGES)
        return id
    }

    private fun update(m: AssistantMessage) { _messages.value = _messages.value.map { if (it.id == m.id) m else it } }

    private companion object {
        /** 引导语展示哪些功能，没注册的自动跳过 */
        val STARTERS = listOf("vehicle_status", "driving_report", "ac_on", "charging_search", "post_create", "feedback_create")
        val GIVE_UP = setOf("算了", "不用了", "不要了", "取消", "没事了", "没事")
        const val MAX_INPUT = 500
        const val MAX_MESSAGES = 200
        const val CONFIRM_TTL_MS = 2 * 60_000L
    }
}
