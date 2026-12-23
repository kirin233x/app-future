package com.carai.app.core.time

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/** 日历 / 日期选择器用的月份计算 */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    val days: Int get() = daysInMonth(year, month)
    val firstDay: LocalDate get() = LocalDate(year, month, 1)

    fun plusMonths(n: Int): YearMonth {
        val index = year * 12 + (month - 1) + n
        return YearMonth(index.floorDiv(12), index.mod(12) + 1)
    }

    override fun compareTo(other: YearMonth): Int = (year * 12 + month).compareTo(other.year * 12 + other.month)

    /** 按周排好的日期，每行 7 个，月外为 null。[mondayFirst] = false 时周日在最左 */
    fun weeks(mondayFirst: Boolean = false): List<List<LocalDate?>> {
        val iso = firstDay.dayOfWeek.isoDayNumber
        val lead = if (mondayFirst) iso - 1 else iso % 7
        val cells: List<LocalDate?> = List(lead) { null } + List(days) { firstDay.plus(it, DateTimeUnit.DAY) }
        return cells.chunked(7).map { if (it.size < 7) it + List(7 - it.size) { null } else it }
    }

    companion object {
        fun of(date: LocalDate) = YearMonth(date.year, date.monthNumber)

        /** [from] 到 [to]（含）的所有月份 */
        fun range(from: LocalDate, to: LocalDate): List<YearMonth> {
            val a = of(from)
            val n = (to.year - a.year) * 12 + (to.monthNumber - a.month)
            return if (n < 0) emptyList() else List(n + 1) { a.plusMonths(it) }
        }
    }
}

fun isLeapYear(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

fun daysInMonth(year: Int, month: Int): Int = when (month) {
    2 -> if (isLeapYear(year)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}
