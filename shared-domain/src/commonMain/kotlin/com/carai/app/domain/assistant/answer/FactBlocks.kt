package com.carai.app.domain.assistant.answer

import com.carai.app.core.json.asString
import com.carai.app.domain.assistant.DataField
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.fact.FactDefinitions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 由客户端写内容的事实：模型只说引用哪个字段、怎么展示，名称、单位、时间、句子、颜色都按业务登记的来 */

/** 一句完整的话，值还是引用。没有登记、是一列数据时返回 null；登记了但没有查到的，说明没有查到 */
internal fun NumberCheck.statement(path: String): String? {
    val field = definitions.field(path) ?: return null
    val value = data.resolve(path)
    if (value == null) {
        reference(path)
        return if (path.substringBefore('.') in data.keys) "${field.title}没有查到" else null
    }
    if (value !is JsonPrimitive) return null
    val live = definitions.output(FactDefinitions.functionOf(path.substringBefore('.')))?.validMinutes != null && staleOf(path) == null && field.named
    return (if (live) "当前" else "") + field.say.replace("%s", reference(path))
}

/** `{"type":"fact"}`：返回要显示的正文，或卡片的节点；引用的字段不存在时返回 null */
internal fun NumberCheck.factBlock(block: JsonObject): Pair<String?, JsonObject?>? {
    val path = pathOf(block) ?: return null
    val sentence = statement(path) ?: return null
    val number = data.resolve(path)?.let { it is JsonPrimitive && !it.isString } == true
    return when (block["presentation"].asString()) {
        "inline" -> reference(path) to null
        "metric" -> if (number) null to node("Metric", path) else "$sentence。" to null
        "badge" -> if (data.resolve(path) != null) null to node("StatusBadge", path) else "$sentence。" to null
        // 不认识的展示方式按句子写
        else -> sentence.removeSuffix("。") + "。" to null
    }
}

/** 推测要写依据，由客户端标明没有核实。依据都不能用时返回 null */
internal fun NumberCheck.inference(block: JsonObject): String? {
    val text = block["text"].asString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val basis = (block["basis"] as? JsonArray).orEmpty().mapNotNull { it.asString()?.let(::clean) }.filter { data.resolve(it) != null }.mapNotNull(::statement).distinct()
    if (basis.isEmpty()) return null
    // 推测里顺口说的状态照样要核对
    return "**可能的原因（AI 推测，没有核实）**\n\n${loose().check(text).source}\n\n依据：${basis.joinToString("；") { it.removeSuffix("。") }}"
}

/** 高风险的回答：模型写的结论不显示，只留它引用的字段，换成客户端的句子。说别的业务的句子照常核对 */
internal fun NumberCheck.statements(markdown: String): NumberCheck.Result {
    val out = StringBuilder()
    val said = HashSet<String>()
    val about = HashSet<String>()
    var dropped = false
    for (line in markdown.lines()) {
        val lead = LEAD.find(line)?.value.orEmpty()
        val sentences = line.removePrefix(lead).split(Regex("(?<=[。！？!?])")).mapNotNull { s ->
            val paths = REFERENCE.findAll(s).map { clean(it.groupValues[1]) }.toList()
            val mine = paths.filter { FactDefinitions.functionOf(it.substringBefore('.')) in definitions.strict }
            about += paths.map { FactDefinitions.functionOf(it.substringBefore('.')) }
            when {
                mine.isNotEmpty() -> { dropped = true; mine.mapNotNull(::statement).filter(said::add).joinToString("") { it.removeSuffix("。") + "。" } }
                paths.isNotEmpty() -> loose().check(s).source
                s.trim().trim('*', '：', ':') in definitions.names -> s
                else -> null.also { if (s.isNotBlank()) dropped = true }
            }?.takeIf { it.isNotEmpty() }
        }
        if (sentences.isNotEmpty()) out.append(lead).append(sentences.joinToString("")).append("\n\n")
    }
    return NumberCheck.Result(out.toString().trim(), dropped, false, about)
}

/** 高风险的回答里一个事实都没有引用：显示查到的结论 */
internal fun NumberCheck.conclusion(): String {
    val found = view.latest.lastOrNull { (ref, _) -> FactDefinitions.functionOf(ref) in definitions.strict && !view.isPast(ref) } ?: return "没有查到能确认的结果，现在无法回答。"
    val fields = definitions.output(FactDefinitions.functionOf(found.first))!!.fields.filter { "[]" !in it.path && data.resolve("${found.first}.${it.path}") != null }
    val shown = fields.filter { it.path == QueryOutput.NOTE }.ifEmpty { fields }
    return shown.mapNotNull { statement("${found.first}.${it.path}") }.joinToString("") { it.removeSuffix("。") + "。" }
}

/** 卡片里写了 `"fact":"$ref:…"` 的，名称、值、单位都由客户端填，模型另外写的不要 */
internal fun NumberCheck.expand(node: JsonElement): JsonElement {
    if (node !is JsonObject) return node
    val fact = (node["props"] as? JsonObject)?.get("fact")
    val path = fact?.let { if (it is JsonObject) pathOf(it) else it.asString()?.let(::clean) }
    val type = node["type"].asString().orEmpty()
    val self = if (fact == null) node else JsonObject(node + node(type, path.orEmpty(), node["props"] as JsonObject))
    return (self["children"] as? JsonArray)?.let { JsonObject(self + ("children" to JsonArray(it.map(::expand)))) } ?: self
}

private fun NumberCheck.node(type: String, path: String, given: JsonObject = JsonObject(emptyMap())): JsonObject {
    val field: DataField? = definitions.field(path)
    val title = JsonPrimitive(field?.title.orEmpty())
    val value = JsonPrimitive("\$ref:$path")
    val props = if (field == null) emptyMap() else when (type) {
        "Metric", "Gauge" -> mapOf("label" to title, "value" to value, "unit" to JsonPrimitive(field.unit))
        "ListItem" -> mapOf("title" to title, "trailing" to JsonPrimitive("{{$path}}${field.unit.let { if (it.isEmpty()) "" else " $it" }}"))
        "StatusBadge" -> mapOf("level" to JsonPrimitive("normal"), "text" to JsonPrimitive(statement(path).orEmpty()))
        "Text" -> mapOf("text" to JsonPrimitive(statement(path).orEmpty()))
        else -> emptyMap()
    }
    // 只留和内容无关的属性
    val style = given.filterKeys { it == "variant" || it == "style" || it == "max" }
    return JsonObject(mapOf("type" to JsonPrimitive(type), "props" to JsonObject(style + props)))
}

private fun pathOf(o: JsonObject) = o["ref"].asString()?.let(::clean)
private fun clean(path: String) = path.trim().removePrefix("{{").removeSuffix("}}").trim().removePrefix("\$ref:")

/** 列表、标题的标记 */
private val LEAD = Regex("^\\s*(?:[-*+>]\\s+|#{1,6}\\s+|\\d+[.)]\\s+)?")
