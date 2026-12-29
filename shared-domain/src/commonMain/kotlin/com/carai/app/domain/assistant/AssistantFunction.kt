package com.carai.app.domain.assistant

import com.carai.app.core.result.AppResult
import com.carai.app.core.router.RouteRequirement
import com.carai.app.domain.verify.Approval
import kotlinx.serialization.json.JsonObject

/** 风险等级决定执行方式。拿不准时往高了定 */
enum class FunctionRisk {
    /** 只读。结果可以交还给大模型继续组织回答 */
    QUERY,
    /** 有副作用但可以轻易撤销：直接执行 */
    LOW,
    /** 影响人身或财产安全：先出确认卡片，再验证指纹 / 面容。大模型和本地模型都不能跳过 */
    HIGH,
}

/**
 * [options] 非空时只接受这些取值。
 * [ask] 缺这个必填参数时问用户的话，如「想搜什么？」。用户接着说的下一句会当作答案
 * [replies] 反问时附上的几个常用答案，用户点一下就行
 * [isAnswer] 这句话像不像这个参数的取值，反问之后和匹配句式时用；不像就按一句新的话处理，免得用户换了话题还被当成答案
 * [find] 本地模型没学过这个参数时，自己从整句话里找取值，如从「这个月开了多少公里」找出「这个月」。只用在模型已经认出是这个功能之后
 * [problem] 检查取值是否合理，不合理时返回给用户看的原因，功能不会执行。本地模型识别出不合理的值，多半是整句听错了，会改问云端或反问用户
 */
data class FunctionParam(
    val name: String, val description: String, val required: Boolean = false, val options: List<String> = emptyList(),
    val ask: String = "还需要告诉我：$description",
    val replies: List<String> = emptyList(),
    val isAnswer: (String) -> Boolean = { true },
    val problem: (String) -> String? = { null },
    val find: (sentence: String) -> String? = { null },
)

/** 一次调用。[args] 来自模型识别，按不可信输入处理 */
data class FunctionCall(
    val name: String, val args: Map<String, String> = emptyMap(),
    /** 用户在确认卡片上同意并验证过身份；只由 [AssistantSession] 填，高风险功能执行时交给业务代码检查 */
    val approval: Approval? = null,
) {
    /** 去掉首尾空白，空串当作没传 */
    fun arg(name: String): String? = args[name]?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * 助手能调用的一个功能，由各业务模块注册，见 docs/modules/assistant.md。
 *
 * @param name 全局唯一，小写加下划线。要让本地小模型也认识它，就在 `intent-model/data/templates.txt` 用同一个名字写语料
 * @param title 给用户看的名字：确认卡片、「你能做什么」都用它
 * @param description 给大模型看的说明：做什么、什么时候该用
 * @param examples 用户原话。完全一致时直接命中，不经过模型；第一条还会作为引导语展示
 * @param patterns 带参数的固定句式，如 `搜索{keyword}`、`充到{percent:number}就停`。整句对上就直接命中，不经过模型；写在前面的优先。
 *   `{参数名}` 取任意内容，`{参数名:number}` 只取数字（含「八十」「百分之八十」）。只写不会有第二种意思的说法
 * @param openers 只说了一半的话，如「搜索」「屏蔽消息」：完全一致时直接反问缺的必填参数；第一条会展示在「能做什么」里
 * @param sayings 带着固定参数的原话 → 参数，如「取消我的预约」→ 打开我的预约页。完全一致时直接调用
 * @param immediate 只能马上执行。用户说的是以后（「十分钟后打开空调」）时先问要不要现在做，不会直接执行。控车类功能要写
 * @param chain 可以和别的功能连着说的短句，如「锁车关空调」里的「锁车」。只写意思唯一的命令，不写「车锁了」这种也可能是陈述的话
 * @param warning 高风险功能的确认卡片上给用户看的提醒，写清楚执行后会怎样
 * @param target 高风险功能这次要操作的对象（如哪辆车、什么指令），出确认卡片时固定下来，确认期间变了就作废；取不到时说明原因，不出卡片。
 *   控车用 `vehicles.order(command)`，执行时带上 [FunctionCall.approval]。不写就是这次调用本身
 * @param output 查询给出哪些数据，大模型据此引用和组合。只有 [FunctionRisk.QUERY] 能写；**不写的只在手机上显示**，内容不会发给云端，见 [localOnly]
 * @param explains 用户问原因、问结果时，这句话归不归这个查询回答。本地先问它，再听小模型的；参数用 [FunctionParam.find] 取
 * @param requires 前置条件（登录 / 协议 / 绑车），不满足时先引导用户完成
 */
class AssistantFunction(
    val name: String,
    val title: String,
    val description: String,
    val risk: FunctionRisk,
    val examples: List<String>,
    val params: List<FunctionParam> = emptyList(),
    val requires: Set<RouteRequirement> = emptySet(),
    val patterns: List<String> = emptyList(),
    val openers: List<String> = emptyList(),
    val sayings: Map<String, Map<String, String>> = emptyMap(),
    val immediate: Boolean = false,
    val chain: List<String> = emptyList(),
    val warning: String? = null,
    val output: QueryOutput? = null,
    val explains: ((sentence: String) -> Boolean)? = null,
    private val target: (suspend () -> AppResult<Any>)? = null,
    private val action: suspend (FunctionCall) -> AssistantReply,
) {
    private val sentences = patterns.map(::SentencePattern)

    init {
        require(output == null || risk == FunctionRisk.QUERY) { "功能 $name 不是查询，不能写 output" }
        require(explains == null || risk == FunctionRisk.QUERY) { "功能 $name 不是查询，不能写 explains" }
        require(openers.isEmpty() || params.any { it.required }) { "功能 $name 没有必填参数，openers 直接写在 examples 里" }
        sentences.forEach { s -> require(s.params.all { n -> params.any { it.name == n } }) { "功能 $name 的句式里有没登记的参数" } }
    }

    /** 查到的内容只在手机上显示：大模型可以要求显示它，但拿不到内容 */
    val localOnly: Boolean get() = risk == FunctionRisk.QUERY && output == null

    /** 「能做什么」列表里点一下替用户说的话。有 [openers] 的先反问，不能照着示例里的取值直接改用户的设置 */
    val suggestion: String get() = openers.firstOrNull() ?: examples.first()

    /** [text] 符合某个句式时，返回带参数的调用 */
    fun matchPattern(text: String): FunctionCall? = sentences.firstNotNullOfOrNull { s -> s.match(text)?.takeIf(::plausible) }?.let { FunctionCall(name, it) }

    /** 「{from}到{to}充电」不能把「我想到附近充电」抢走：每个参数都得像样 */
    private fun plausible(args: Map<String, String>) = params.all { p -> args[p.name]?.let(p.isAnswer) ?: true }

    /** 参数取值不合理的原因，没有问题时为 null */
    fun problem(call: FunctionCall): String? = params.firstNotNullOfOrNull { p -> call.arg(p.name)?.let(p.problem) }

    /** 这次要用户确认的对象 */
    internal suspend fun targetOf(call: FunctionCall): AppResult<Any> = target?.invoke() ?: AppResult.Success(call)

    /** 参数不合理时不执行，返回原因 */
    suspend fun execute(call: FunctionCall): AssistantReply = problem(call)?.let { AssistantReply.Failed(it) } ?: action(call)
}

/** 「能做什么」的分组，按这里的顺序展示；几个模块可以同一组 */
enum class SkillGroup(val title: String) { VEHICLE("车辆"), SERVICE("服务"), COMMUNITY("社区"), SHOPPING("订单与优惠"), MESSAGE("消息"), APP("App") }

/** 一个业务模块提供的一组功能。在 `AppGraph.assistant` 里登记；页面层的功能写在 ui 的 `AssistantSkills` */
interface AssistantSkill {
    val id: String
    /** 在「能做什么」里归到哪一组 */
    val group: SkillGroup
    val functions: List<AssistantFunction>
}

/** 功能的执行结果 */
sealed interface AssistantReply {
    val text: String

    /** 结构化的结果，字段登记在 [AssistantFunction.output]。大模型只能拿到登记过的字段，拿不到 [text] */
    val data: JsonObject? get() = null

    /**
     * 一句话。[suggestions] 显示成可以点的快捷回复。
     * [undo] 改了用户的设置时写上怎么改回去，助手会附一个「撤销」；设置后来又被改过的，返回 [changedSince] 不要硬改
     */
    data class Text(override val text: String, val suggestions: List<String> = emptyList(), override val data: JsonObject? = null, val undo: (suspend () -> AssistantReply)? = null) : AssistantReply

    /** 打开页面：[page] 是路由表里的页面名，登录、绑车等条件照常校验 */
    data class Open(val page: String, override val text: String, val params: Map<String, String> = emptyMap()) : AssistantReply

    /**
     * 查询的默认展示：[dsl] 是 GenUI 的界面描述，用 `$ref:<dataKey>.字段` 引用 [data]。没有大模型时直接显示它；
     * 有大模型时，模型拿到的是 [data] 里登记过的字段，自己决定怎么显示。
     */
    data class Card(override val text: String, val dataKey: String, override val data: JsonObject, val dsl: String) : AssistantReply

    data class Failed(override val text: String) : AssistantReply

    companion object {
        val changedSince = Failed("设置后来又改过了，没有撤销")
    }
}
