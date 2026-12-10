package com.carai.app.core.time

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * 日期时间工具（基于 kotlinx-datetime，三端一致）。
 *
 * 格式化 pattern 支持：yyyy yy MM M dd d HH H mm m ss s SSS，以及 '字面量'（单引号包裹），其余字符原样输出。
 * ```
 * DateTimes.format(instant)                          // 2026-12-10 08:30:00
 * DateTimes.format(instant, "MM月dd日 HH:mm")         // 12月10日 08:30
 * DateTimes.parse("2026-12-10 08:30:00")             // Instant?
 * DateTimes.relative(instant, clock.now())           // 刚刚 / 5分钟前 / 昨天 08:30 / 12-10 08:30
 * ```
 * 默认时区为设备当前时区。
 */
object DateTimes {
    const val DEFAULT_PATTERN = "yyyy-MM-dd HH:mm:ss"
    const val DATE_PATTERN = "yyyy-MM-dd"

    fun timeZone(): TimeZone = TimeZone.currentSystemDefault()

    fun fromMillis(epochMillis: Long): Instant = Instant.fromEpochMilliseconds(epochMillis)

    fun format(instant: Instant, pattern: String = DEFAULT_PATTERN, tz: TimeZone = timeZone()): String =
        formatInternal(instant.toLocalDateTime(tz), pattern, instant.toEpochMilliseconds())

    fun formatMillis(epochMillis: Long, pattern: String = DEFAULT_PATTERN, tz: TimeZone = timeZone()): String =
        format(fromMillis(epochMillis), pattern, tz)

    fun format(dateTime: LocalDateTime, pattern: String = DEFAULT_PATTERN): String =
        formatInternal(dateTime, pattern, null)

    fun format(date: LocalDate, pattern: String = DATE_PATTERN): String =
        formatInternal(LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, 0, 0, 0), pattern, null)

    /** 按 pattern 解析为 Instant（只支持定宽数字 token，如 yyyy-MM-dd HH:mm:ss）。失败返回 null。 */
    fun parse(text: String, pattern: String = DEFAULT_PATTERN, tz: TimeZone = timeZone()): Instant? =
        parseLocal(text, pattern)?.toInstant(tz)

    fun parseLocal(text: String, pattern: String = DEFAULT_PATTERN): LocalDateTime? {
        var year = 1970; var month = 1; var day = 1; var hour = 0; var minute = 0; var second = 0; var nano = 0
        var ti = 0
        var pi = 0
        try {
            while (pi < pattern.length) {
                val c = pattern[pi]
                if (c in TOKEN_CHARS) {
                    var len = 1
                    while (pi + len < pattern.length && pattern[pi + len] == c) len++
                    val digits = readDigits(text, ti, if (len == 1) 2 else len, flexible = len == 1)
                    val value = digits.toInt()
                    when (c) {
                        'y' -> year = if (len == 2) 2000 + value else value
                        'M' -> month = value
                        'd' -> day = value
                        'H' -> hour = value
                        'm' -> minute = value
                        's' -> second = value
                        'S' -> nano = value * 1_000_000
                    }
                    ti += digits.length
                    pi += len
                } else {
                    if (ti >= text.length || text[ti] != c) return null
                    ti++
                    pi++
                }
            }
            if (ti != text.length) return null
            return LocalDateTime(year, month, day, hour, minute, second, nano)
        } catch (_: Throwable) {
            return null
        }
    }

    /** ISO-8601（如 2026-12-10T08:30:00Z / +08:00）。失败返回 null。 */
    fun parseIso(text: String): Instant? = try {
        Instant.parse(text)
    } catch (_: Throwable) {
        null
    }

    fun today(tz: TimeZone = timeZone(), clock: AppClock = SystemClock): LocalDate =
        clock.now().toLocalDateTime(tz).date

    fun startOfDay(instant: Instant, tz: TimeZone = timeZone()): Instant =
        instant.toLocalDateTime(tz).date.atStartOfDayIn(tz)

    fun isSameDay(a: Instant, b: Instant, tz: TimeZone = timeZone()): Boolean =
        a.toLocalDateTime(tz).date == b.toLocalDateTime(tz).date

    /** b - a 的自然日差（跨午夜算 1 天） */
    fun daysBetween(a: Instant, b: Instant, tz: TimeZone = timeZone()): Int =
        a.toLocalDateTime(tz).date.daysUntil(b.toLocalDateTime(tz).date)

    fun weekdayName(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        else -> "周日"
    }

    /**
     * 列表 / 消息常用的相对时间：
     * < 1 分钟「刚刚」，< 1 小时「N分钟前」，今天「HH:mm」，昨天「昨天 HH:mm」，今年「MM-dd HH:mm」，更早「yyyy-MM-dd」。
     * 未来时间按绝对时间显示。
     */
    fun relative(instant: Instant, now: Instant, tz: TimeZone = timeZone()): String {
        val diffMs = now.toEpochMilliseconds() - instant.toEpochMilliseconds()
        if (diffMs < 0) return format(instant, "yyyy-MM-dd HH:mm", tz)
        if (diffMs < 60_000) return "刚刚"
        if (diffMs < 3_600_000) return "${diffMs / 60_000}分钟前"
        val day = instant.toLocalDateTime(tz).date
        val today = now.toLocalDateTime(tz).date
        return when {
            day == today -> format(instant, "HH:mm", tz)
            day == today.minus(DatePeriod(days = 1)) -> format(instant, "'昨天' HH:mm", tz)
            day.year == today.year -> format(instant, "MM-dd HH:mm", tz)
            else -> format(instant, DATE_PATTERN, tz)
        }
    }

    /** 时长：65_000 → "01:05"，3_725_000 → "1:02:05" */
    fun formatDuration(millis: Long): String {
        val total = (millis / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "$h:${m.pad2()}:${s.pad2()}" else "${m.pad2()}:${s.pad2()}"
    }

    // ---- internal ----

    private const val TOKEN_CHARS = "yMdHmsS"

    private fun formatInternal(dt: LocalDateTime, pattern: String, epochMillis: Long?): String {
        val sb = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\'') {
                val end = pattern.indexOf('\'', i + 1)
                if (end < 0) {
                    sb.append(pattern.substring(i + 1)); break
                }
                sb.append(pattern, i + 1, end)
                i = end + 1
                continue
            }
            if (c in TOKEN_CHARS) {
                var len = 1
                while (i + len < pattern.length && pattern[i + len] == c) len++
                val value: Int = when (c) {
                    'y' -> if (len == 2) dt.year % 100 else dt.year
                    'M' -> dt.monthNumber
                    'd' -> dt.dayOfMonth
                    'H' -> dt.hour
                    'm' -> dt.minute
                    's' -> dt.second
                    else -> epochMillis?.let { (it % 1000).toInt().let { ms -> if (ms < 0) ms + 1000 else ms } } ?: (dt.nanosecond / 1_000_000)
                }
                sb.append(value.toString().padStart(len, '0'))
                i += len
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun readDigits(text: String, start: Int, width: Int, flexible: Boolean): String {
        var end = start
        while (end < text.length && end - start < width && text[end].isDigit()) end++
        val got = text.substring(start, end)
        require(got.isNotEmpty() && (flexible || got.length == width)) { "expect $width digits at $start" }
        return got
    }

    private fun Long.pad2() = toString().padStart(2, '0')
}
