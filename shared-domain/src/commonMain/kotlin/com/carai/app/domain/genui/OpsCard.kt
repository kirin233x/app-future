package com.carai.app.domain.genui

import com.carai.app.core.json.path
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.dsl.LiteralDigitPolicy
import com.carai.app.domain.genui.dsl.ParserConfig
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.TemplatePart
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.registry.PropType
import com.carai.app.domain.genui.tools.ToolDef
import com.carai.app.domain.genui.tools.ToolParam
import com.carai.app.domain.genui.tools.ToolRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 后台配置的一块界面，已经检查过，可以直接用 `RenderNode` 画 */
class OpsCard(val id: String, val root: UiNode, val data: DataContext) {
    /** [card] 为空时 [reason] 是不能用的原因；没有下发时两个都为空 */
    class Result(val card: OpsCard?, val reason: String = "")

    companion object {
        /** 这个版本认识的格式。加了组件或属性就加 1，后台按它决定给哪些版本下发 */
        const val VERSION = 2
        const val OPEN_LINK = "open_link"
        private const val MAX_VALUES = 500
        private const val MAX_CHARS = 16_000
        private const val MAX_DEPTH = 20
        private const val MAX_ITEMS = 20
        private val PER_ITEM = setOf("Chart", "Timeline")

        private val components = ComponentRegistry.default().without("VehicleControlPanel")

        /** 能做的事只有打开链接，和助手的功能表无关：后台不能让 App 控车、下单、调原生能力 */
        private val tools = ToolRegistry(listOf(ToolDef(OPEN_LINK, "打开链接", listOf(ToolParam("link", "carai:// 或 https:// 链接", required = true)), dataKey = "")))

        private val parser = DslParser(components, tools, ParserConfig(LiteralDigitPolicy.ALLOW, maxDepth = 6, maxNodes = 60))

        /**
         * 格式：`{"version": 1, "id": "winter_check", "ui": {组件树}, "data": {数据}}`，见 docs/guide/ops-card.md。
         * 运营内容缺一块、错一个字都可能误导用户，所以和助手的卡片不同：**有任何问题就整块不显示**，不猜、不降级。
         */
        fun parse(json: JsonElement?): Result {
            if (json == null || json is JsonNull) return Result(null)
            return runCatching { check(json) }.getOrElse { Result(null, "解析异常：${it::class.simpleName}") }
        }

        private fun check(json: JsonElement): Result {
            if (!withinLimits(json)) return Result(null, "内容太大或嵌套太深")
            val version = (json.path("version") as? JsonPrimitive)?.intOrNull ?: return Result(null, "没有 version")
            if (version !in 1..VERSION) return Result(null, "不支持版本 $version")
            val id = (json.path("id") as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            if (id.isEmpty()) return Result(null, "没有 id")
            val ui = json.path("ui") ?: return Result(null, "没有 ui")
            val parsed = parser.parse(ui)
            val root = parsed.root
            if (root == null || parsed.issues.isNotEmpty()) return Result(null, parsed.issues.first().toString())
            val data = DataContext((json.path("data") as? JsonObject).orEmpty())
            problem(root, data)?.let { return Result(null, it) }
            return Result(OpsCard(id, root, data))
        }

        /** 不用递归：嵌套特别深时递归本身就会崩溃 */
        private fun withinLimits(json: JsonElement): Boolean {
            var values = 0
            var chars = 0
            var layer = listOf(json)
            repeat(MAX_DEPTH) {
                if (layer.isEmpty()) return true
                values += layer.size
                layer.forEach { e -> if (e is JsonPrimitive) chars += e.content.length else if (e is JsonObject) chars += e.keys.sumOf { it.length } }
                if (values > MAX_VALUES || chars > MAX_CHARS) return false
                layer = layer.flatMap { e -> if (e is JsonObject) e.values else if (e is JsonArray) e else emptyList() }
            }
            return layer.isEmpty()
        }

        /** 界面里引用的数据都要有，链接都要能认，返回第一个问题 */
        private fun problem(node: UiNode, ctx: DataContext): String? {
            node.action?.let { a ->
                val link = (a.args["link"] as JsonPrimitive).content
                if (!link.startsWith("carai://") && !link.startsWith("https://")) return "${node.type} 的链接不能打开"
            }
            val source = node.props["source"]
            val items = if (source == null) listOf(ctx) else {
                val array = (source as? PropValue.Ref)?.let { ctx.resolve(it.path) } as? JsonArray
                if (array == null || array.size !in 1..MAX_ITEMS) return "${node.type} 的列表要有 1 到 $MAX_ITEMS 条"
                array.map(ctx::withItem)
            }
            node.props.filterKeys { it != "source" }.forEach { (name, value) ->
                val number = components[node.type]?.prop(name)?.type == PropType.NUMBER
                // 图表和时间线的属性取自每一项，列表的标题取自外层
                (if (node.type in PER_ITEM) items else listOf(ctx)).forEach { c ->
                    if (if (number) Binder.number(value, c) == null else refs(value).any { c.resolve(it) !is JsonPrimitive }) return "${node.type}.$name 引用的数据不存在"
                }
            }
            node.children.forEach { child -> items.forEach { c -> problem(child, c)?.let { return it } } }
            return null
        }

        private fun refs(value: PropValue): List<String> = when (value) {
            is PropValue.Ref -> listOf(value.path)
            is PropValue.Template -> value.parts.filterIsInstance<TemplatePart.Ref>().map { it.path }
            else -> emptyList()
        }
    }
}
