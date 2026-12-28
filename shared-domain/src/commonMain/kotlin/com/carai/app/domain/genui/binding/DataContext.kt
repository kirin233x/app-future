package com.carai.app.domain.genui.binding

import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.TemplatePart
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * 渲染时的数据上下文：key 为工具的 dataKey（vehicle / charging / control），
 * 列表模板渲染时额外注入 `item`。
 */
class DataContext(private val roots: Map<String, JsonElement> = emptyMap()) {

    fun with(key: String, value: JsonElement): DataContext = DataContext(roots + (key to value))

    /** 只留最近加入的 [count] 份 */
    fun latest(count: Int): DataContext = if (roots.size <= count) this else DataContext(roots.entries.toList().takeLast(count).associate { it.key to it.value })

    fun withItem(item: JsonElement): DataContext = with("item", item)

    val keys: Set<String> get() = roots.keys

    /** 解析 `vehicle.tires.rear_left.pressure_kpa` / `charging.stations[0].name`，不存在返回 null */
    fun resolve(path: String): JsonElement? {
        val segments = parsePath(path) ?: return null
        var cur: JsonElement? = roots[segments.firstOrNull() as? String ?: return null]
        for (seg in segments.drop(1)) {
            cur = when {
                cur is JsonObject && seg is String -> cur[seg]
                cur is JsonArray && seg is Int -> cur.getOrNull(seg)
                else -> null
            }
            if (cur == null) return null
        }
        return cur?.takeUnless { it is JsonNull }
    }

    companion object {
        private val SEGMENT = Regex("""^([A-Za-z_][A-Za-z0-9_]*)((?:\[\d+\])*)$""")

        /** 返回 String（字段名）和 Int（数组下标）混合的路径段；非法路径返回 null */
        fun parsePath(path: String): List<Any>? {
            if (path.isBlank()) return null
            val out = mutableListOf<Any>()
            for (part in path.trim().split('.')) {
                val m = SEGMENT.matchEntire(part) ?: return null
                out += m.groupValues[1]
                Regex("""\[(\d+)\]""").findAll(m.groupValues[2]).forEach { out += it.groupValues[1].toInt() }
            }
            return out
        }
    }
}

/**
 * 把属性值解析成最终展示内容。引用不到的数据显示为 [MISSING]，并打日志，不会崩溃。
 */
object Binder {
    const val MISSING = "--"
    private const val TAG = "Binder"
    private const val MAX_POINTS = 31
    private val REF = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")

    fun text(value: PropValue?, ctx: DataContext): String? = when (value) {
        null -> null
        is PropValue.Str -> value.value
        is PropValue.Bool -> if (value.value) "是" else "否"
        is PropValue.Ref -> ctx.resolve(value.path)?.let(::format) ?: missing(value.path)
        is PropValue.Template -> value.parts.joinToString("") { part ->
            when (part) {
                is TemplatePart.Literal -> part.text
                is TemplatePart.Ref -> ctx.resolve(part.path)?.let(::format) ?: missing(part.path)
            }
        }
    }

    /** 填好 Markdown 里的 `{{路径}}`。数据按原样显示：里面的链接和标记不生效，它可能来自用户或商家 */
    fun markdown(text: String, ctx: DataContext): String = REF.replace(text) { m ->
        val path = m.groupValues[1].trim().removePrefix("\$ref:")
        ctx.resolve(path)?.let { if (it is JsonPrimitive) Markdown.escape(format(it).replace('\n', ' ')) else null } ?: missing(path)
    }

    fun number(value: PropValue?, ctx: DataContext): Double? {
        val ref = value as? PropValue.Ref ?: return null
        val el = ctx.resolve(ref.path)
        val n = asNumber(el)
        if (n == null) GenUiLog.w(TAG, "数值引用无效：${ref.path} -> $el")
        return n
    }

    fun asNumber(el: JsonElement?): Double? = (el as? JsonPrimitive)?.let { if (it.isString) it.content.toDoubleOrNull() else it.doubleOrNull }?.takeIf { it.isFinite() }

    fun array(value: PropValue?, ctx: DataContext): JsonArray? {
        val ref = value as? PropValue.Ref ?: return null
        val el = ctx.resolve(ref.path)
        if (el !is JsonArray) GenUiLog.w(TAG, "列表数据源不是数组：${ref.path} -> $el")
        return el as? JsonArray
    }

    /** 图表的点：数组每一项的（横轴文字, 数值）。没有数值的是 null，图上留空 */
    fun points(source: PropValue?, label: PropValue?, value: PropValue?, ctx: DataContext): List<Pair<String, Double?>> =
        array(source, ctx).orEmpty().take(MAX_POINTS).map { ctx.withItem(it).let { c -> text(label, c).orEmpty() to number(value, c) } }

    fun format(el: JsonElement): String = when (el) {
        is JsonPrimitive -> when {
            el.isString -> el.content
            el.booleanOrNull != null -> if (el.booleanOrNull == true) "是" else "否"
            else -> el.doubleOrNull?.let(::formatNumber) ?: el.content
        }
        else -> el.toString()
    }

    fun formatNumber(d: Double): String {
        if (d == d.toLong().toDouble()) return d.toLong().toString()
        val scaled = kotlin.math.round(d * 100).toLong()
        val intPart = scaled / 100
        val frac = (kotlin.math.abs(scaled) % 100).toString().padStart(2, '0').trimEnd('0')
        return if (frac.isEmpty()) intPart.toString() else "$intPart.$frac"
    }

    private fun missing(path: String): String {
        GenUiLog.w(TAG, "引用的数据不存在：$path")
        return MISSING
    }
}
