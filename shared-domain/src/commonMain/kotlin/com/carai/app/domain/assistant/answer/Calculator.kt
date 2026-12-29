package com.carai.app.domain.assistant.answer

import com.carai.app.core.json.asString
import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.tools.ToolDef
import com.carai.app.domain.genui.tools.ToolParam
import kotlin.math.abs
import kotlin.math.round
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 大模型要比较、合计时用的计算器：数字从查询结果里取，由代码计算，模型不自己算。
 * 缺一个数就算不了，不会当成 0；单位不同的也不算。
 */
class Calculator(private val registry: AssistantRegistry) {
    private class Problem(message: String) : Exception(message)

    /** 成功时返回 `{value, abs, direction, unit}`，算不了时返回 `{error}` */
    fun run(args: Map<String, String>, data: DataContext): JsonObject = try {
        calculate(args, data)
    } catch (e: Problem) {
        buildJsonObject { put("error", e.message) }
    }

    private fun calculate(args: Map<String, String>, data: DataContext): JsonObject {
        val op = Op.entries.find { it.id == args["op"] } ?: throw Problem("op 只能是 ${Op.entries.joinToString(" / ") { it.id }}")
        if (op.pair) {
            val a = path(args, "a")
            val b = path(args, "b")
            val unit = unitOf(a, data)
            if (unit != unitOf(b, data)) throw Problem("$a 和 $b 的单位不同，不能比较")
            val (x, y) = single(a, data) to single(b, data)
            if (op == Op.SUBTRACT) return result(x - y, unit)
            if (y <= 0) throw Problem("$b 不大于 0，算不出百分比")
            return result((x - y) / y * 100, "%")
        }
        val path = path(args, "values")
        val all = many(path, data)
        val value = when (op) {
            Op.SUM -> all.sum()
            Op.AVERAGE -> all.average()
            Op.MAX -> all.max()
            else -> all.min()
        }
        return result(value, unitOf(path, data))
    }

    private fun result(value: Double, unit: String): JsonObject {
        val v = round(value * 100) / 100
        if (!v.isFinite()) throw Problem("数字太大")
        return buildJsonObject {
            put("value", v)
            put("abs", abs(v))
            put("direction", if (v > 0) "增加" else if (v < 0) "减少" else "持平")
            put("unit", unit)
        }
    }

    private fun path(args: Map<String, String>, name: String) = args[name]?.trim()?.removePrefix("\$ref:")?.takeIf { it.isNotEmpty() } ?: throw Problem("缺少参数 $name")

    private fun single(path: String, data: DataContext): Double = numberOf(data.resolve(path)) ?: throw Problem("没有数据：$path")

    /** `x.days[].km`：每一项的 km，有一项没有就不算，免得合计少了却看不出来 */
    private fun many(path: String, data: DataContext): List<Double> {
        val array = data.resolve(path.substringBefore("[]")) as? JsonArray
        if ("[]" !in path || array.isNullOrEmpty()) throw Problem("没有数据：$path。values 要写成 数据.列表[].字段")
        return array.map { item -> numberOf(data.withItem(item).resolve("item" + path.substringAfter("[]"))) ?: throw Problem("$path 里有一项没有数据，不能合计") }
    }

    private fun numberOf(e: JsonElement?): Double? = (e as? JsonPrimitive)?.takeIf { !it.isString }?.let(Binder::asNumber)

    private fun unitOf(path: String, data: DataContext): String {
        val ref = path.substringBefore('.')
        if (ref.startsWith("${NAME}_")) return data.resolve("$ref.unit").asString().orEmpty()
        val field = path.substringAfter('.', "").replace(INDEX, "[]")
        return registry[ref.substringBeforeLast('_')]?.output?.fields?.find { it.path == field }?.unit.orEmpty()
    }

    private enum class Op(val id: String, val pair: Boolean = false) { SUBTRACT("subtract", true), PERCENT_CHANGE("percent_change", true), SUM("sum"), AVERAGE("average"), MAX("max"), MIN("min") }

    companion object {
        const val NAME = "calculate"
        /** 结果里带单位的数 */
        val VALUES = setOf("value", "abs")
        private val PATHS = listOf("a", "b", "values")

        /** 用到了哪几份数据 */
        fun refs(args: Map<String, String>): Set<String> = PATHS.mapNotNull { args[it]?.trim()?.removePrefix("\$ref:")?.substringBefore('.') }.toSet()
        private val INDEX = Regex("\\[\\d+\\]")

        val tool = ToolDef(
            NAME, "计算查到的数字：两个数相减（a - b）、变化百分比（(a - b) / b），或一组数的合计、平均、最大、最小。结果字段：value、abs（绝对值）、direction（增加 / 减少 / 持平）、unit",
            listOf(
                ToolParam("op", "算什么", Op.entries.map { it.id }, required = true),
                ToolParam("a", "数据路径，如 trip_summary_1.distance_km。subtract 和 percent_change 用"),
                ToolParam("b", "数据路径，比较的基准，如 trip_summary_2.distance_km"),
                ToolParam("values", "一组数的路径，如 trip_summary_1.days[].distance_km。其余的用"),
            ),
            dataKey = NAME,
        )
    }
}
