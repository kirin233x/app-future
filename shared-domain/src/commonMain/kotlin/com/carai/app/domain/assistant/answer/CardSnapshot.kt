package com.carai.app.domain.assistant.answer

import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.TemplatePart
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.domain.genui.tools.ToolRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 卡片存成历史的样子：去掉动作，数据只留画得出这张卡片的那几项 */
internal object CardSnapshot {
    fun take(node: UiNode, data: DataContext): Pair<JsonObject, JsonObject> {
        val paths = buildSet { node.walk { n -> n.props.values.forEach { addAll(refs(it)) } } }.map { it.split('.') }
        val fields = paths.filter { it.first() == ITEM && it.size > 1 }.map { it[1].substringBefore('[') }.toSet()
        val kept = paths.filter { it.first() != ITEM }.groupBy({ it.first().substringBefore('[') }, { it.getOrNull(1)?.substringBefore('[') }).mapNotNull { (root, keys) ->
            data.resolve(root)?.let { v -> root to if (v is JsonObject && null !in keys) JsonObject(v.filterKeys { it in keys }.mapValues { (_, x) -> rows(x, fields) }) else rows(v, fields) }
        }
        return json(node) to JsonObject(kept.toMap())
    }

    /** 重新走一遍校验：App 升级后组件可能变了。没有登记任何功能，所以不会有能点的按钮 */
    fun restore(node: JsonObject, data: JsonObject?, components: ComponentRegistry): Pair<UiNode, DataContext>? =
        DslParser(components, ToolRegistry(emptyList())).parse(node).root?.let { it to DataContext(data.orEmpty()) }

    private fun rows(e: JsonElement, fields: Set<String>): JsonElement =
        if (e is JsonArray && fields.isNotEmpty()) JsonArray(e.map { r -> if (r is JsonObject) JsonObject(r.filterKeys { it in fields }) else r }) else e

    private fun refs(v: PropValue): List<String> = when (v) {
        is PropValue.Ref -> listOf(v.path)
        is PropValue.Template -> v.parts.mapNotNull { (it as? TemplatePart.Ref)?.path }
        is PropValue.Str, is PropValue.Bool -> emptyList()
    }

    private fun json(n: UiNode): JsonObject = buildJsonObject {
        put("type", n.type)
        put("props", JsonObject(n.props.mapValues { (_, v) -> value(v) }))
        if (n.children.isNotEmpty()) put("children", JsonArray(n.children.map(::json)))
    }

    private fun value(v: PropValue): JsonPrimitive = when (v) {
        is PropValue.Str -> JsonPrimitive(v.value)
        is PropValue.Bool -> JsonPrimitive(v.value)
        is PropValue.Ref -> JsonPrimitive("\$ref:${v.path}")
        is PropValue.Template -> JsonPrimitive(v.parts.joinToString("") { if (it is TemplatePart.Literal) it.text else "{{${(it as TemplatePart.Ref).path}}}" })
    }

    private const val ITEM = "item"
}
