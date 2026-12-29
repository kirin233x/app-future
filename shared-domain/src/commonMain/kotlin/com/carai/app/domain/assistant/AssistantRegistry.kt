package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.fact.FactDefinitions
import com.carai.app.domain.genui.tools.Risk
import com.carai.app.domain.genui.tools.ToolDef
import com.carai.app.domain.genui.tools.ToolParam
import com.carai.app.domain.genui.tools.ToolRegistry

/**
 * 助手功能登记表：本地识别、大模型的 function calling、卡片按钮能调用什么，都以这里为准。
 */
class AssistantRegistry {
    private val byName = LinkedHashMap<String, AssistantFunction>()

    private val groupOf = HashMap<String, SkillGroup>()

    /** 固定说法 → 调用；几百条，查表比逐条比对快。重复时先登记的优先 */
    private val sayings = HashMap<String, FunctionCall>()

    val functions: List<AssistantFunction> get() = byName.values.toList()

    /** 各功能登记的数据，核对大模型写的内容时用。又登记了新的功能就重新建 */
    val facts: FactDefinitions get() = definitions ?: FactDefinitions(functions).also { definitions = it }
    private var definitions: FactDefinitions? = null

    /** 按分组列出全部功能，没有功能的组不出现 */
    val grouped: List<Pair<SkillGroup, List<AssistantFunction>>>
        get() = SkillGroup.entries.map { g -> g to functions.filter { groupOf[it.name] == g } }.filter { it.second.isNotEmpty() }

    operator fun get(name: String): AssistantFunction? = byName[name]

    fun register(vararg skills: AssistantSkill) {
        skills.flatMap { s -> s.functions.map { s to it } }.forEach { (skill, f) ->
            require(NAME.matches(f.name)) { "功能名只能用小写字母、数字和下划线：${f.name}" }
            require(f.name !in byName) { "功能重名：${f.name}（${skill.id}）" }
            require(f.examples.isNotEmpty()) { "功能 ${f.name} 至少要写一条 examples" }
            byName[f.name] = f
            definitions = null
            groupOf[f.name] = skill.group
            f.sayings.forEach { (said, args) -> simplify(said).let { if (it !in sayings) sayings[it] = FunctionCall(f.name, args) } }
        }
    }

    /** 用户原话和 examples / openers 一致（忽略标点、空格、语气词） */
    fun matchExample(text: String): AssistantFunction? {
        val key = simplify(text)
        // 有必填参数的功能，原话里带着参数，要交给模型去取
        return if (key.isEmpty()) null else functions.firstOrNull { f -> f.params.none { it.required } && f.examples.any { simplify(it) == key } }
            ?: functions.firstOrNull { f -> f.openers.any { simplify(it) == key } }
    }

    /** 用户原话和 sayings 一致，或符合某个功能的句式（忽略首尾的标点和语气词）；参数里的标点和空格保留 */
    fun matchPattern(text: String): FunctionCall? {
        val said = clean(text)
        return sayings[simplify(text)] ?: functions.firstNotNullOfOrNull { it.matchPattern(said) }
    }

    /** 去掉首尾的标点和语气词 */
    fun clean(text: String): String = text.trim { !it.isLetterOrDigit() && it != '%' && it != '％' }.replace(FILLER, "").trim()

    /** 只保留登记过的参数，枚举参数取值不对的丢弃。返回 null 表示缺必填参数 */
    fun sanitize(call: FunctionCall): FunctionCall? {
        val f = this[call.name] ?: return null
        val args = f.params.mapNotNull { p ->
            call.arg(p.name)?.take(MAX_ARG_LENGTH)?.takeIf { p.options.isEmpty() || it in p.options }?.let { p.name to it }
        }.toMap()
        return if (f.params.any { it.required && it.name !in args }) null else FunctionCall(f.name, args)
    }

    /** 供 GenUI 使用：大模型的 tools 描述、卡片按钮的合法性检查。[readOnly] 只给查询 */
    fun toToolRegistry(readOnly: Boolean = false): ToolRegistry = ToolRegistry(
        functions.filter { !readOnly || it.risk == FunctionRisk.QUERY }.map { f -> ToolDef(f.name, f.description + (if (f.immediate) "。只能马上执行，不能定时" else "") + f.output?.describe().orEmpty(), f.params.map { ToolParam(it.name, it.description, it.options, it.required) }, dataKey = f.name) },
    ) { name ->
        when (this[name]?.risk) {
            FunctionRisk.QUERY -> Risk.QUERY
            FunctionRisk.LOW -> Risk.LOW
            else -> Risk.HIGH
        }
    }

    private companion object {
        val NAME = Regex("^[a-z][a-z0-9_]*$")
        val FILLER = Regex("^(请|麻烦|帮我|给我)+|(吧|一下|呗|谢谢)+$")
        const val MAX_ARG_LENGTH = 1000

        fun simplify(text: String) = text.lowercase().filter { it.isLetterOrDigit() }.replace(FILLER, "")
    }
}
