package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.YearMonth
import com.carai.app.core.time.daysInMonth
import com.carai.app.uikit.i18n.AppFormats
import com.carai.app.uikit.i18n.LocalAppLanguage
import com.tencent.kuikly.compose.foundation.layout.RowScope
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Modifier
import kotlin.math.abs
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * 日期选择（年 / 月 / 日三列滚轮，底部弹出）。选区间或需要看星期时用 [DateRangePickerSheet] / [AppCalendar]。
 * ```
 * var show by remember { mutableStateOf(false) }
 * DatePickerSheet(show, initial = date, onDismiss = { show = false }) { date = it; show = false }
 * ```
 */
@Composable
fun DatePickerSheet(
    visible: Boolean,
    initial: LocalDate,
    onDismiss: () -> Unit,
    title: String = i18n("ui_pick_date"),
    min: LocalDate = LocalDate(1950, 1, 1),
    max: LocalDate = LocalDate(2050, 12, 31),
    onConfirm: (LocalDate) -> Unit,
) {
    var date by remember(rememberOpenCount(visible)) { mutableStateOf(initial.coerceIn(min, max)) }
    PickerSheet(visible, title, onDismiss, { onConfirm(date) }) { WheelRow { DateWheels(date, { date = it }, min, max) } }
}

@Composable
private fun RowScope.DateWheels(date: LocalDate, onChange: (LocalDate) -> Unit, min: LocalDate, max: LocalDate) {
    val years = min.year..max.year
    val months = (if (date.year == min.year) min.monthNumber else 1)..(if (date.year == max.year) max.monthNumber else 12)
    val days = (if (YearMonth.of(date) == YearMonth.of(min)) min.dayOfMonth else 1)..(if (YearMonth.of(date) == YearMonth.of(max)) max.dayOfMonth else YearMonth.of(date).days)
    // 换年月后日期可能不存在（1 月 31 日 → 2 月），先收到当月最后一天，再收到可选范围
    fun pick(y: Int, m: Int, d: Int) = onChange(LocalDate(y, m, d.coerceAtMost(daysInMonth(y, m))).coerceIn(min, max))
    WheelPicker(remember(years, LocalAppLanguage.current) { years.map { i18n("ui_year", it) } }, date.year - years.first, { pick(years.first + it, date.monthNumber, date.dayOfMonth) }, Modifier.weight(1.2f), highlight = false)
    WheelPicker(months.map { AppFormats.month(it) }, date.monthNumber - months.first, { pick(date.year, months.first + it, date.dayOfMonth) }, Modifier.weight(1f), highlight = false)
    WheelPicker(days.map { i18n("ui_day", it) }, date.dayOfMonth - days.first, { pick(date.year, date.monthNumber, days.first + it) }, Modifier.weight(1f), highlight = false)
}

/**
 * 时间选择（时 / 分）。
 * `TimePickerSheet(show, LocalTime(22, 0), onDismiss = { show = false }, minuteStep = 15) { time = it; show = false }`
 * @param minuteStep 分钟间隔：预约类一般 15 或 30
 * @param min 最早时间，[max] 最晚时间（含）；限制了范围时滚轮不循环
 */
@Composable
fun TimePickerSheet(
    visible: Boolean,
    initial: LocalTime,
    onDismiss: () -> Unit,
    title: String = i18n("ui_pick_time"),
    minuteStep: Int = 1,
    min: LocalTime = LocalTime(0, 0),
    max: LocalTime = LocalTime(23, 59),
    onConfirm: (LocalTime) -> Unit,
) {
    var time by remember(rememberOpenCount(visible)) { mutableStateOf(initial.snap(minuteStep, min, max)) }
    PickerSheet(visible, title, onDismiss, { onConfirm(time) }) { WheelRow { TimeWheels(time, { time = it }, minuteStep, min, max) } }
}

@Composable
private fun RowScope.TimeWheels(time: LocalTime, onChange: (LocalTime) -> Unit, step: Int, min: LocalTime, max: LocalTime) {
    val hours = (min.hour..max.hour).filter { minutesOf(it, step, min, max).isNotEmpty() }
    val minutes = minutesOf(time.hour, step, min, max)
    WheelPicker(hours.map { i18n("ui_hour", two(it)) }, hours.indexOf(time.hour), { i -> onChange(LocalTime(hours[i], time.minute).snap(step, min, max)) }, Modifier.weight(1f), loop = hours.size == 24, highlight = false)
    WheelPicker(minutes.map { i18n("ui_minute", two(it)) }, minutes.indexOf(time.minute), { i -> minutes.getOrNull(i)?.let { onChange(LocalTime(time.hour, it)) } }, Modifier.weight(1f), loop = minutes.size * step >= 60, highlight = false)
}

private fun two(n: Int) = n.toString().padStart(2, '0')

private fun minutesOf(hour: Int, step: Int, min: LocalTime, max: LocalTime): List<Int> =
    (0 until 60 step step.coerceAtLeast(1)).filter { LocalTime(hour, it) in min..max }

/** 对齐到最近的可选时间 */
private fun LocalTime.snap(step: Int, min: LocalTime, max: LocalTime): LocalTime {
    val all = (min.hour..max.hour).flatMap { h -> minutesOf(h, step, min, max).map { LocalTime(h, it) } }
    val self = hour * 60 + minute
    return all.minByOrNull { abs(it.hour * 60 + it.minute - self) } ?: min
}

/**
 * 日期 + 时间（预约到店、预约充电）：第一列是「12月24日 周四」，后两列时、分。
 * `DateTimePickerSheet(show, value, min = now, max = in30Days, onDismiss = { show = false }, minuteStep = 30) { value = it; show = false }`
 */
@Composable
fun DateTimePickerSheet(
    visible: Boolean,
    initial: LocalDateTime,
    min: LocalDateTime,
    max: LocalDateTime,
    onDismiss: () -> Unit,
    title: String = i18n("ui_pick_time"),
    minuteStep: Int = 1,
    onConfirm: (LocalDateTime) -> Unit,
) {
    fun range(d: LocalDate) = (if (d == min.date) min.time else LocalTime(0, 0)) to (if (d == max.date) max.time else LocalTime(23, 59))
    fun of(d: LocalDate, t: LocalTime) = range(d).let { (a, b) -> LocalDateTime(d, t.snap(minuteStep, a, b)) }
    var value by remember(rememberOpenCount(visible)) { mutableStateOf(initial.coerceIn(min, max).let { of(it.date, it.time) }) }
    val dates = remember(min.date, max.date) { List((min.date.daysUntil(max.date) + 1).coerceAtLeast(1)) { min.date.plus(it, DateTimeUnit.DAY) } }
    PickerSheet(visible, title, onDismiss, { onConfirm(value) }) {
        WheelRow {
            WheelPicker(remember(dates, LocalAppLanguage.current) { dates.map(AppFormats::monthDay) }, dates.indexOf(value.date), { value = of(dates[it], value.time) }, Modifier.weight(1.7f), highlight = false)
            val (a, b) = range(value.date)
            TimeWheels(value.time, { value = LocalDateTime(value.date, it) }, minuteStep, a, b)
        }
    }
}

/** 「周四」 / 「Thu」，随当前语言 */
fun weekdayName(date: LocalDate): String = LocaleFormats.of(AppLocale.current).weekday(date.dayOfWeek)
