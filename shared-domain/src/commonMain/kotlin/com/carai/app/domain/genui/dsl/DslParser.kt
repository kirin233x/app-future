package com.carai.app.domain.genui.dsl

import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.registry.ActionPolicy
import com.carai.app.domain.genui.registry.Binding
import com.carai.app.domain.genui.registry.ChildPolicy
import com.carai.app.domain.genui.registry.ComponentDef
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.registry.PropSpec
import com.carai.app.domain.genui.registry.PropType
import com.carai.app.domain.genui.tools.ToolRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

data class ParseIssue(val path: String, val message: String, val fatal: Boolean = false) {
    override fun toString() = "${if (fatal) "ERROR" else "WARN"} $path: $message"
}

data class ParseResult(val root: UiNode?, val issues: List<ParseIssue>) {
    val ok: Boolean get() = root != null
}

/** 模型在文本里直接写数字时的处理方式 */
enum class LiteralDigitPolicy {
    /** 数字替换为「*」，并打日志（默认：违规一眼可见） */
    MASK,
    /** 只打日志 */
    WARN,
    /** 允许：内容是后台配的，不是模型编的 */
    ALLOW,
}

data class ParserConfig(
    val literalDigits: LiteralDigitPolicy = LiteralDigitPolicy.MASK,
    val maxDepth: Int = 12,
    val maxNodes: Int = 300,
    /** 一段文字最多多少字，超出的截掉 */
    val maxText: Int = 2000,
)

/**
 * 把模型输出的 JSON DSL 解析为 [UiNode] 树。
 *
 * 原则：任何输入都不抛异常。未注册组件、未注册属性、类型不对的属性、非法动作
 * 都会被丢弃或降级，并记录在 [ParseResult.issues] 中、同时打日志。
 */
class DslParser(
    private val components: ComponentRegistry = ComponentRegistry.default(),
    private val tools: ToolRegistry = ToolRegistry.default(),
    private val config: ParserConfig = ParserConfig(),
) {
    private val json = Json { isLenient = true }

    fun parse(raw: String): ParseResult = parse { extractJson(raw, it) }

    fun parse(element: JsonElement): ParseResult = parse { element }

    private fun parse(read: (MutableList<ParseIssue>) -> JsonElement?): ParseResult {
        val issues = mutableListOf<ParseIssue>()
        val root = try {
            read(issues)?.let { parseRoot(it, issues) }
        } catch (t: Throwable) {
            issues += ParseIssue("root", "解析异常：${t.message}", fatal = true)
            null
        }
        if (root == null && issues.none { it.fatal }) {
            issues += ParseIssue("root", "没有可渲染的节点", fatal = true)
        }
        issues.forEach { GenUiLog.w(TAG, it.toString()) }
        return ParseResult(root, issues)
    }

    /** 容忍 ```json 代码块、前后多余文字 */
    private fun extractJson(raw: String, issues: MutableList<ParseIssue>): JsonElement? {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            text = text.substringBeforeLast("```").trim()
        }
        val start = text.indexOfFirst { it == '{' || it == '[' }
        val end = text.indexOfLast { it == '}' || it == ']' }
        if (start < 0 || end <= start) {
            issues += ParseIssue("root", "输出中没有 JSON", fatal = true)
            return null
        }
        if (start > 0 || end < text.length - 1) {
            issues += ParseIssue("root", "JSON 前后有多余内容，已忽略")
        }
        return try {
            json.parseToJsonElement(text.substring(start, end + 1))
        } catch (t: Throwable) {
            issues += ParseIssue("root", "JSON 格式错误：${t.message?.take(120)}", fatal = true)
            null
        }
    }

    private fun parseRoot(element: JsonElement, issues: MutableList<ParseIssue>): UiNode? {
        val state = State(issues)
        return when (element) {
            is JsonArray -> {
                issues += ParseIssue("root", "根节点是数组，已包装为 Column")
                val children = element.mapIndexedNotNull { i, e -> parseNode(e, "root[$i]", 1, state) }
                if (children.isEmpty()) null else UiNode("Column", children = children)
            }
            else -> parseNode(element, "root", 0, state)
        }
    }

    private class State(val issues: MutableList<ParseIssue>) {
        var count = 0
    }

    private fun parseNode(element: JsonElement, path: String, depth: Int, st: State): UiNode? {
        val issues = st.issues
        if (depth > config.maxDepth) {
            issues += ParseIssue(path, "嵌套超过 ${config.maxDepth} 层，已丢弃")
            return null
        }
        if (++st.count > config.maxNodes) {
            if (st.count == config.maxNodes + 1) issues += ParseIssue(path, "节点数超过 ${config.maxNodes}，后续节点丢弃")
            return null
        }
        val obj = element as? JsonObject ?: run {
            issues += ParseIssue(path, "节点不是对象，已丢弃")
            return null
        }
        val type = (obj["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val def = type?.let { components[it] }
        val childrenJson = obj["children"] as? JsonArray

        if (def == null) {
            // 未注册组件：有子节点则降级为 Column 保留子节点，否则丢弃
            if (childrenJson != null && childrenJson.isNotEmpty()) {
                issues += ParseIssue(path, "未注册组件 \"$type\"，已降级为 Column")
                val children = childrenJson.mapIndexedNotNull { i, e -> parseNode(e, "$path.children[$i]", depth + 1, st) }
                return if (children.isEmpty()) null else UiNode("Column", children = children)
            }
            issues += ParseIssue(path, "未注册组件 \"$type\"，已丢弃")
            return null
        }

        val nodePath = "$path<${def.name}>"
        val props = parseProps(def, obj["props"], nodePath, issues) ?: return null

        var children = parseChildren(def, obj["children"], childrenJson, nodePath, depth, st)
        val action = parseAction(def, obj["action"], nodePath, issues)
        if (def.action == ActionPolicy.REQUIRED && action == null) {
            issues += ParseIssue(nodePath, "${def.name} 必须绑定合法的 action，已丢弃", fatal = false)
            return null
        }

        // 只能放固定子节点的容器：空的不显示；绑定了数组时只留一个模板
        if (def.children is ChildPolicy.Only) {
            children = normalizeItems(def, props, children, nodePath, issues) ?: return null
        }
        return UiNode(def.name, props, children, action)
    }

    private fun parseProps(
        def: ComponentDef, propsJson: JsonElement?, path: String, issues: MutableList<ParseIssue>,
    ): Map<String, PropValue>? {
        val out = linkedMapOf<String, PropValue>()
        val obj = when (propsJson) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonObject -> propsJson
            else -> {
                issues += ParseIssue(path, "props 不是对象，已忽略")
                JsonObject(emptyMap())
            }
        }
        for ((key, value) in obj) {
            val spec = def.prop(key)
            if (spec == null) {
                issues += ParseIssue("$path.$key", "未注册属性，已丢弃")
                continue
            }
            convert(spec, value, "$path.$key", issues)?.let { out[key] = it }
        }
        for (spec in def.props) {
            if (spec.name in out) continue
            if (spec.default != null) {
                out[spec.name] = PropValue.Str(spec.default)
            } else if (spec.required) {
                issues += ParseIssue(path, "缺少必填属性 ${spec.name}，节点已丢弃")
                return null
            }
        }
        return out
    }

    private fun convert(spec: PropSpec, value: JsonElement, path: String, issues: MutableList<ParseIssue>): PropValue? {
        val prim = value as? JsonPrimitive
        if (prim == null || prim is JsonNull) {
            issues += ParseIssue(path, "类型错误（期望 ${spec.type}，实际 ${value::class.simpleName}），已丢弃")
            return null
        }
        val str = prim.takeIf { it.isString }?.content
        val ref = str?.trim()?.takeIf { it.startsWith(REF_PREFIX) }?.removePrefix(REF_PREFIX)?.trim()

        if (ref != null) {
            if (spec.binding == Binding.LITERAL) {
                issues += ParseIssue(path, "该属性不支持数据引用，已丢弃")
                return null
            }
            if (DataContext.parsePath(ref) == null) {
                issues += ParseIssue(path, "引用路径非法：$ref，已丢弃")
                return null
            }
            return PropValue.Ref(ref)
        }
        if (spec.binding == Binding.REF_ONLY) {
            issues += ParseIssue(path, "数值/数据源必须写成 \$ref:路径，模型直接写的值 \"${prim.content}\" 已丢弃")
            return null
        }

        return when (spec.type) {
            PropType.ENUM -> {
                val v = str?.trim()?.lowercase()
                val match = spec.enumValues.firstOrNull { it.lowercase() == v }
                if (match != null) PropValue.Str(match) else {
                    issues += ParseIssue(path, "非法枚举值 \"${prim.content}\"${spec.default?.let { "，降级为 $it" } ?: "，已丢弃"}")
                    spec.default?.let { PropValue.Str(it) }
                }
            }
            PropType.BOOLEAN -> {
                val b = prim.booleanOrNull ?: str?.toBooleanStrictOrNull()
                if (b == null) {
                    issues += ParseIssue(path, "类型错误（期望布尔），已丢弃"); null
                } else PropValue.Bool(b)
            }
            PropType.NUMBER -> null // REF_ONLY 已处理
            PropType.STRING -> {
                if (str == null) issues += ParseIssue(path, "类型错误（期望文本），已按文本处理")
                parseText(prim.content, path, issues)
            }
        }
    }

    /** 解析带 {{path}} 的文本，并对模型直接写出的数字做检查 */
    private fun parseText(text: String, path: String, issues: MutableList<ParseIssue>): PropValue {
        if (text.length > config.maxText) {
            issues += ParseIssue(path, "文字超过 ${config.maxText} 字，已截断")
            return parseText(text.take(config.maxText).substringBeforeLast("{{", text.take(config.maxText)), path, issues)
        }
        val parts = mutableListOf<TemplatePart>()
        var last = 0
        for (m in TEMPLATE.findAll(text)) {
            if (m.range.first > last) parts += literal(text.substring(last, m.range.first), path, issues)
            val p = m.groupValues[1].trim().removePrefix(REF_PREFIX).trim()
            if (DataContext.parsePath(p) != null) parts += TemplatePart.Ref(p)
            else {
                issues += ParseIssue(path, "模板引用路径非法：$p，已替换为空")
            }
            last = m.range.last + 1
        }
        if (last < text.length) parts += literal(text.substring(last), path, issues)
        return if (parts.size == 1 && parts[0] is TemplatePart.Literal) {
            PropValue.Str((parts[0] as TemplatePart.Literal).text)
        } else PropValue.Template(parts)
    }

    private fun literal(text: String, path: String, issues: MutableList<ParseIssue>): TemplatePart.Literal {
        if (text.none { it.isDigit() }) return TemplatePart.Literal(text)
        return when (config.literalDigits) {
            LiteralDigitPolicy.ALLOW -> TemplatePart.Literal(text)
            LiteralDigitPolicy.WARN -> {
                issues += ParseIssue(path, "文本中包含模型直接写出的数字：\"$text\"")
                TemplatePart.Literal(text)
            }
            LiteralDigitPolicy.MASK -> {
                issues += ParseIssue(path, "文本中包含模型直接写出的数字，已遮蔽：\"$text\"")
                TemplatePart.Literal(text.map { if (it.isDigit()) '*' else it }.joinToString(""))
            }
        }
    }

    private fun parseChildren(
        def: ComponentDef, raw: JsonElement?, arr: JsonArray?, path: String, depth: Int, st: State,
    ): List<UiNode> {
        if (raw == null || raw is JsonNull) return emptyList()
        if (arr == null) {
            st.issues += ParseIssue(path, "children 不是数组，已忽略")
            return emptyList()
        }
        if (def.children == ChildPolicy.None) {
            if (arr.isNotEmpty()) st.issues += ParseIssue(path, "${def.name} 不允许子节点，已忽略 ${arr.size} 个")
            return emptyList()
        }
        val parsed = arr.mapIndexedNotNull { i, e -> parseNode(e, "$path.children[$i]", depth + 1, st) }
        val only = def.children as? ChildPolicy.Only ?: return parsed
        return parsed.filter {
            val ok = it.type in only.types
            if (!ok) st.issues += ParseIssue(path, "${def.name} 只允许 ${only.types} 子节点，已丢弃 ${it.type}")
            ok
        }
    }

    private fun normalizeItems(
        def: ComponentDef, props: Map<String, PropValue>, children: List<UiNode>, path: String, issues: MutableList<ParseIssue>,
    ): List<UiNode>? {
        if (children.isEmpty()) {
            issues += ParseIssue(path, "${def.name} 没有可用的子节点，已丢弃")
            return null
        }
        if (props["source"] != null && children.size > 1) {
            issues += ParseIssue(path, "${def.name} 绑定了 source，只使用第一个子节点作为模板")
            return children.take(1)
        }
        return children
    }

    private fun parseAction(def: ComponentDef, raw: JsonElement?, path: String, issues: MutableList<ParseIssue>): ActionBinding? {
        if (raw == null || raw is JsonNull) return null
        if (def.action == ActionPolicy.NONE) {
            issues += ParseIssue(path, "${def.name} 不支持 action，已忽略")
            return null
        }
        val obj = raw as? JsonObject ?: run {
            issues += ParseIssue("$path.action", "action 不是对象，已丢弃"); return null
        }
        val toolName = (obj["tool"] as? JsonPrimitive)?.content
        val tool = toolName?.let { tools[it] }
        if (tool == null) {
            issues += ParseIssue("$path.action", "未注册的 tool \"$toolName\"，已丢弃")
            return null
        }
        if (def.allowedTools != null && tool.name !in def.allowedTools) {
            issues += ParseIssue("$path.action", "${def.name} 不允许绑定 ${tool.name}，已丢弃")
            return null
        }
        val argsIn = obj["args"] as? JsonObject ?: JsonObject(emptyMap())
        val args = linkedMapOf<String, JsonElement>()
        for ((k, v) in argsIn) {
            val p = tool.param(k)
            val s = (v as? JsonPrimitive)?.content
            when {
                p == null -> issues += ParseIssue("$path.action.args.$k", "未注册参数，已丢弃")
                s == null -> issues += ParseIssue("$path.action.args.$k", "参数类型错误，已丢弃")
                p.enumValues.isNotEmpty() && s !in p.enumValues ->
                    issues += ParseIssue("$path.action.args.$k", "非法取值 \"$s\"，已丢弃")
                else -> args[k] = JsonPrimitive(s)
            }
        }
        val missing = tool.params.filter { it.required && it.name !in args }
        if (missing.isNotEmpty()) {
            issues += ParseIssue("$path.action", "缺少必填参数 ${missing.map { it.name }}，action 已丢弃")
            return null
        }
        return ActionBinding(tool.name, JsonObject(args))
    }

    companion object {
        private const val TAG = "DslParser"
        const val REF_PREFIX = "\$ref:"
        private val TEMPLATE = Regex("""\{\{\s*([^{}]+?)\s*\}\}""")
    }
}
