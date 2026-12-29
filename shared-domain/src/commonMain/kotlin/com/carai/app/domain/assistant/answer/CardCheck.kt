package com.carai.app.domain.assistant.answer

import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.TemplatePart
import com.carai.app.domain.genui.dsl.UiNode

/** 卡片按 [NumberCheck] 同一套规则检查：名称、单位、说法要和引用的字段对得上。有一处对不上，整张不显示，返回 null */
internal fun NumberCheck.card(node: UiNode, item: String? = null): UiNode? {
    node.props.values.forEach { use(it.source(), item) }
    val source = (node.props["source"] as? PropValue.Ref)?.path ?: item
    val name = NAMES.firstOrNull { node.props[it] is PropValue.Str || node.props[it] is PropValue.Template }
    val about = name?.let { node.props.getValue(it).source() }.orEmpty()
    val props = node.props.toMutableMap()
    for ((key, value) in node.props) {
        if (key !in TEXTS && value !is PropValue.Ref || key == "source") continue
        val r = check(value.source(), if (key == name) "" else about, source)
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
    return node.copy(props = props, children = node.children.map { card(it, source) ?: return null })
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
    for (m in REF.findAll(source)) {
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
private val REF = Regex("\\{\\{([^{}]*)\\}\\}")
