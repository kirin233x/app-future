package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.time.DateTimes
import com.carai.app.uikit.components.AppCalendar
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.CascadePickerSheet
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.DatePickerSheet
import com.carai.app.uikit.components.DateRangePickerSheet
import com.carai.app.uikit.components.DateTimePickerSheet
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.MultiTextPickerSheet
import com.carai.app.uikit.components.PickerNode
import com.carai.app.uikit.components.TextPickerSheet
import com.carai.app.uikit.components.TimePickerSheet
import com.carai.app.uikit.components.WheelPicker
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.size
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun DemoScope.PickerDemo() {
    val now = remember { graph.clock.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val today = now.date
    var open by remember { mutableStateOf("") }
    val close = { open = "" }
    var date by remember { mutableStateOf(today) }
    var time by remember { mutableStateOf(LocalTime(22, 30)) }
    var at by remember { mutableStateOf<LocalDateTime?>(null) }
    var seat by remember { mutableStateOf(1) }
    var size by remember { mutableStateOf(listOf(1, 0)) }
    var model by remember { mutableStateOf(listOf<String>()) }
    var city by remember { mutableStateOf(listOf("广东省", "深圳市", "南山区")) }
    val seats = listOf("5 座", "6 座", "7 座")
    val sizes = listOf(listOf("S", "M", "L", "XL"), listOf("黑色", "白色", "灰色"))
    DemoSection("滚轮（内嵌）") {
        var a by remember { mutableStateOf(8) }
        WheelPicker((0..23).map { "$it 时" }, a, { a = it }, visibleCount = 5, loop = true)
        DemoValue("选中 $a 时")
    }
    DemoSection("底部面板") {
        Column {
            ListItem("日期", DateTimes.format(date), onClick = { open = "date" })
            AppDivider()
            ListItem("时间", time.toString().take(5), onClick = { open = "time" })
            AppDivider()
            ListItem("日期 + 时间（半小时一档）", at?.let { DateTimes.format(it, "MM-dd HH:mm") } ?: "请选择", onClick = { open = "at" })
            AppDivider()
            ListItem("单列", seats[seat], onClick = { open = "seat" })
            AppDivider()
            ListItem("多列", size.mapIndexed { c, i -> sizes[c][i] }.joinToString(" / "), onClick = { open = "size" })
            AppDivider()
            ListItem("联动", model.joinToString(" ").ifEmpty { "请选择" }, onClick = { open = "model" })
            AppDivider()
            ListItem("城市", city.joinToString(" "), onClick = { open = "city" })
        }
    }
    DatePickerSheet(open == "date", date, close, min = today, max = today.plus(400, DateTimeUnit.DAY)) { date = it; close() }
    TimePickerSheet(open == "time", time, close, minuteStep = 5) { time = it; close() }
    DateTimePickerSheet(open == "at", at ?: now, now, LocalDateTime(today.plus(14, DateTimeUnit.DAY), LocalTime(18, 0)), close, "预约到店", minuteStep = 30) { at = it; close() }
    TextPickerSheet(open == "seat", seats, seat, close, "座位数") { seat = it; close() }
    MultiTextPickerSheet(open == "size", sizes, size, close, "尺码与颜色") { size = it; close() }
    CascadePickerSheet(open == "model", DemoCars, close, "选择车型", model, levels = 3) { model = it.map { n -> n.label }; close() }
    CityPickerSheet(open == "city", close, initial = city, levels = 3) { city = it.map { r -> r.name }; close() }
}

internal val DemoCars = listOf(
    PickerNode("轿车", children = listOf(PickerNode("C7", children = listOf(PickerNode("长续航版"), PickerNode("性能版"))), PickerNode("C5", children = listOf(PickerNode("标准版"))))),
    PickerNode("SUV", children = listOf(PickerNode("X9", children = listOf(PickerNode("五座版"), PickerNode("六座版"), PickerNode("行政版"))), PickerNode("X7", children = listOf(PickerNode("标准版"), PickerNode("四驱版"))))),
)

@Composable
internal fun DemoScope.CalendarDemo() {
    val today = remember { DateTimes.today(clock = graph.clock) }
    var day by remember { mutableStateOf<LocalDate?>(null) }
    var open by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    DemoSection("日期区间") {
        ListItem("取车 – 还车", range?.let { "${DateTimes.format(it.first, "MM-dd")} – ${DateTimes.format(it.second, "MM-dd")}" } ?: "最多 14 天", onClick = { open = true })
    }
    DemoSection("内嵌月历（圆点 = 有行程）") {
        AppCalendar(day, { day = it }, min = today, max = today.plus(90, DateTimeUnit.DAY), today = today, marks = setOf(today.plus(3, DateTimeUnit.DAY), today.plus(5, DateTimeUnit.DAY)))
    }
    DateRangePickerSheet(open, { open = false }, today, today.plus(90, DateTimeUnit.DAY), "选择租期", range, maxDays = 14, startLabel = "取车", endLabel = "还车") { a, b -> range = a to b; open = false }
}
