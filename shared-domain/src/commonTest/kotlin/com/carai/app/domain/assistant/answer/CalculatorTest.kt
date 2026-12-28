package com.carai.app.domain.assistant.answer

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.asString
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.genui.binding.DataContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.Json

class CalculatorTest {
    private val calculator = Calculator(AppGraph(CoreGraph.forTest(), AppConfig()).assistant)
    private val data = DataContext()
        .with("trip_summary_1", Json.parseToJsonElement("""{"distance_km":120.5,"energy_kwh":17,"zero":0,"range":"这周","days":[{"distance_km":20.5},{"distance_km":0},{"distance_km":100}]}"""))
        .with("trip_summary_2", Json.parseToJsonElement("""{"distance_km":100,"days":[{"distance_km":1},{"label":"没有里程"}]}"""))

    private fun run(vararg args: Pair<String, String>) = calculator.run(args.toMap(), data)
    private fun values(op: String, path: String) = run("op" to op, "values" to path)

    @Test
    fun comparesAndSums() {
        fun assertResult(value: Double, direction: String, unit: String, r: Map<String, *>) =
            assertEquals(listOf("$value", direction, unit), listOf("value", "direction", "unit").map { r[it].toString().trim('"') })
        assertResult(20.5, "增加", "km", run("op" to "subtract", "a" to "trip_summary_1.distance_km", "b" to "trip_summary_2.distance_km"))
        assertResult(-17.01, "减少", "%", run("op" to "percent_change", "a" to "\$ref:trip_summary_2.distance_km", "b" to "trip_summary_1.distance_km"))
        assertResult(120.5, "增加", "km", values("sum", "trip_summary_1.days[].distance_km"))
        assertResult(100.0, "增加", "km", values("max", "trip_summary_1.days[].distance_km"))
        assertResult(0.0, "持平", "km", values("min", "trip_summary_1.days[].distance_km"))
        assertResult(40.17, "增加", "km", values("average", "trip_summary_1.days[].distance_km"))
    }

    /** 算不了就说算不了，不能当成 0 */
    @Test
    fun refusesWhatCannotBeCalculated() {
        mapOf(
            "没有这个数" to run("op" to "subtract", "a" to "trip_summary_1.none", "b" to "trip_summary_2.distance_km"),
            "没有这份数据" to run("op" to "subtract", "a" to "trip_summary_9.distance_km", "b" to "trip_summary_2.distance_km"),
            "文字" to run("op" to "subtract", "a" to "trip_summary_1.range", "b" to "trip_summary_2.distance_km"),
            "单位不同" to run("op" to "subtract", "a" to "trip_summary_1.distance_km", "b" to "trip_summary_1.energy_kwh"),
            "除以 0" to run("op" to "percent_change", "a" to "trip_summary_1.days[0].distance_km", "b" to "trip_summary_1.days[1].distance_km"),
            "有一天没有数据" to values("sum", "trip_summary_2.days[].distance_km"),
            "不是列表" to values("sum", "trip_summary_1.distance_km"),
            "缺参数" to run("op" to "subtract", "a" to "trip_summary_1.distance_km"),
            "不会的算法" to run("op" to "sqrt"),
        ).forEach { (why, r) -> assertNotNull(r["error"].asString(), "$why：$r") }
    }
}
