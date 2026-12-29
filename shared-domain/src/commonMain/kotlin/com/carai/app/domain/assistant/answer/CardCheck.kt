package com.carai.app.domain.assistant.answer

import com.carai.app.domain.assistant.fact.FactDefinitions
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.TemplatePart
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.registry.ComponentRegistry
import kotlinx.serialization.json.JsonPrimitive

/**
 * 卡片按 [NumberCheck] 同一套规则检查：名称、单位、说法要和引用的字段对得上。有一处对不上，整张不显示，返回 null。
 * 引用的字段登记了严重程度的，颜色按登记的来。
 * @param about 前面说过哪些功能的数据
 */
internal fun NumberCheck.card(node: UiNode, about: Set<String> = emptySet()): UiNode? {
    val touched = about + functions(node)
    val safe = if (strict && touched.any { it in definitions.strict }) plain(node) ?: return null else node
    return loose().checked(safe, null, touched)
}

/** 卡片里引用了哪些功能 */
internal fun functions(node: UiNode): Set<String> = buildSet { node.walk { n -> n.props.values.forEach { v -> REFERENCE.findAll(v.source()).forEach { add(FactDefinitions.functionOf(it.groupValues[1].substringBefore('.'))) } } } }

private fun NumberCheck.checked(node: UiNode, item: String?, touched: Set<String>): UiNode? {
    node.props.values.forEach { use(it.source(), item) }
    val source = (node.props["source"] as? PropValue.Ref)?.path ?: item
    val name = NAMES.firstOrNull { node.props[it] is PropValue.Str || node.props[it] is PropValue.Template }
    val about = name?.let { node.props.getValue(it).source() }.orEmpty()
    val props = node.props.toMutableMap()
    for ((key, value) in node.props) {
        if (key !in TEXTS && value !is PropValue.Ref || key == "source") continue
        val r = check(value.source(), if (key == name) "" else about, source, touched)
        if (r.wrong) return null
        // 数值属性只能是引用，单位和时间写在别的属性里；表格里单独一个数，单位在表头或行名里
        if (key in TEXTS && !(value.bare() && staleOf(full(value.path(), source)) == null)) props[key] = parsed(r.source, value)
    }
    (node.props["value"] as? PropValue.Ref)?.path?.let { path ->
        val full = full(path, source)
        unitOf(full).takeIf { it.isNotEmpty() }?.let { props["unit"] = PropValue.Str(it) }
        val stale = staleOf(full)
        if (stale != null && name != null) props[name] = parsed("$about{{$stale}}", node.props.getValue(name))
    }
    if (node.type in LEVELED) levelOf(node, source)?.let { props["level"] = it }
    return node.copy(props = props, children = node.children.map { checked(it, source, touched) ?: return null })
}

/** 引用了几个就按最要紧的 */
private fun NumberCheck.levelOf(node: UiNode, source: String?): PropValue? {
    val paths = node.props.filterKeys { it != "level" && it != "source" }.values.flatMap { v -> REFERENCE.findAll(v.source()).map { it.groupValues[1] } }
    val fields = paths.mapNotNull { p -> definitions.field(full(p, source))?.let { p to it } }
    fields.firstNotNullOfOrNull { (p, f) -> f.levelPath?.let { p.substringBeforeLast('.') + "." + it.substringAfterLast('.') } }?.let { return PropValue.Ref(it) }
    return fields.mapNotNull { (p, f) -> (data.resolve(full(p, source)) as? JsonPrimitive)?.let { f.level?.invoke(it) } }.maxByOrNull(ComponentRegistry.LEVELS::indexOf)?.let(PropValue::Str)
}

/** 高风险的卡片：模型写的标题和说明不要，只留引用和登记过的名称 */
private fun NumberCheck.plain(node: UiNode, titled: String? = null): UiNode? {
    val path = (node.props["value"] ?: node.props["trailing"] ?: node.props["text"])?.source()?.let { REFERENCE.find(it)?.groupValues?.get(1) }
    val title = path?.let { definitions.field(full(it, titled))?.title }
    val source = (node.props["source"] as? PropValue.Ref)?.path ?: titled
    val props = node.props.mapNotNull { (key, value) ->
        if (key !in TEXTS || value is PropValue.Ref) return@mapNotNull key to value
        val refs = REFERENCE.findAll(value.source()).map { it.value }.toList()
        val text = value.source()
        when {
            refs.isNotEmpty() -> key to parsed(refs.joinToString("："), value)
            text in definitions.names || text in NEUTRAL -> key to value
            node.action != null -> definitions.titleOf(node.action.tool)?.let { key to PropValue.Str(it) } ?: return null
            key in NAMES && title != null -> key to PropValue.Str(title)
            else -> null
        }
    }.toMap()
    // 本来就只有一段字的，字没有了就不要了
    if (node.children.isEmpty() && "source" !in props && props.keys.none { it in TEXTS || it == "value" }) return null
    val children = node.children.mapNotNull { plain(it, source) }
    return if (node.children.isNotEmpty() && children.isEmpty()) null else node.copy(props = props, children = children)
}

/** `item.x` 是 [source] 里每一项的 x，登记的字段都一样，看第一项就行 */
private fun full(path: String, source: String?) = if (source != null && path.startsWith("item.")) "$source[0]${path.removePrefix("item")}" else path

private fun PropValue.bare() = this is PropValue.Ref || (this is PropValue.Template && parts.size == 1)

private fun PropValue.path() = source().removePrefix("{{").removeSuffix("}}")

private fun PropValue.source(): String = when (this) {
    is PropValue.Str -> value
    is PropValue.Bool -> ""
    is PropValue.Ref -> "{{$path}}"
    is PropValue.Template -> parts.joinToString("") { if (it is TemplatePart.Literal) it.text else "{{${(it as TemplatePart.Ref).path}}}" }
}

private fun parsed(source: String, old: PropValue): PropValue {
    if (source == old.source()) return old
    val parts = mutableListOf<TemplatePart>()
    var from = 0
    for (m in REFERENCE.findAll(source)) {
        if (m.range.first > from) parts += TemplatePart.Literal(source.substring(from, m.range.first))
        parts += TemplatePart.Ref(m.groupValues[1])
        from = m.range.last + 1
    }
    if (from < source.length) parts += TemplatePart.Literal(source.substring(from))
    return PropValue.Template(parts)
}

/** 说明这一项是什么的属性，按顺序取第一个有的 */
private val NAMES = listOf("title", "label")
private val TEXTS = setOf("title", "label", "text", "subtitle", "trailing", "note", "a", "b", "c")
/** 有颜色的组件 */
private val LEVELED = setOf("StatusBadge", "Gauge", "ListItem", "Metric")
/** 说不上对错的表头 */
private val NEUTRAL = setOf("项目", "时间", "结果", "状态", "操作")
internal val REFERENCE = Regex("\\{\\{([^{}]*)\\}\\}")
