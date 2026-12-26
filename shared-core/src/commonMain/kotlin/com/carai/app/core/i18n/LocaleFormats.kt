package com.carai.app.core.i18n

import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.core.util.format
import com.carai.app.core.util.toChineseShort
import com.carai.app.core.util.withThousands
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

/**
 * 按语言的日期 / 数字格式。页面里 `AppFormats.current.relative(...)`，其它地方 `core.i18n.formats`。
 * 需要固定格式（接口参数、文件名）时用 `DateTimes.format`，不要用这里的方法。
 */
interface LocaleFormats {
    /** 2026年12月9日 / Dec 9, 2026 */
    fun date(time: Instant, tz: TimeZone = DateTimes.timeZone()): String
    /** 12月9日 / Dec 9 */
    fun monthDay(time: Instant, tz: TimeZone = DateTimes.timeZone()): String
    /** 08:05（两种语言都用 24 小时制，与车机一致） */
    fun time(time: Instant, tz: TimeZone = DateTimes.timeZone()): String = DateTimes.format(time, "HH:mm", tz)
    fun dateTime(time: Instant, tz: TimeZone = DateTimes.timeZone()): String = "${date(time, tz)} ${time(time, tz)}"
    /** 周三 / Wed */
    fun weekday(day: DayOfWeek): String
    /** 刚刚 / 5分钟前 / 昨天 08:30；Just now / 5 min ago / Yesterday 08:30 */
    fun relative(time: Instant, now: Instant, tz: TimeZone = DateTimes.timeZone()): String
    /** 大数缩写：1.2万 / 12K */
    fun count(n: Long): String
    /** 千分位 + 固定小数位 */
    fun number(value: Double, decimals: Int = 0): String {
        val text = abs(value).format(decimals)
        val sign = if (value < 0 && text.any { it in '1'..'9' }) "-" else ""
        val fraction = text.substringAfter('.', "")
        return sign + text.substringBefore('.').toLong().withThousands() + if (fraction.isEmpty()) "" else ".$fraction"
    }

    companion object {
        private val table = StringTable<LocaleFormats>(zhHans = ZhFormats, en = EnFormats)
        fun of(language: AppLanguage): LocaleFormats = table.of(language)
    }
}

private object ZhFormats : LocaleFormats {
    override fun date(time: Instant, tz: TimeZone) = DateTimes.format(time, "yyyy年M月d日", tz)
    override fun monthDay(time: Instant, tz: TimeZone) = DateTimes.format(time, "M月d日", tz)
    override fun weekday(day: DayOfWeek) = DateTimes.weekdayName(day)
    override fun relative(time: Instant, now: Instant, tz: TimeZone) =
        relative(time, now, tz, "刚刚", { "${it}分钟前" }, "昨天", { DateTimes.format(it, "yyyy-MM-dd HH:mm") }) { t, sameYear -> if (sameYear) DateTimes.format(t, "MM-dd HH:mm") else DateTimes.format(t, "yyyy-MM-dd") }
    override fun count(n: Long) = Formats.trimZero(n.toChineseShort())
}

private object EnFormats : LocaleFormats {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val days = mapOf(
        DayOfWeek.MONDAY to "Mon", DayOfWeek.TUESDAY to "Tue", DayOfWeek.WEDNESDAY to "Wed", DayOfWeek.THURSDAY to "Thu",
        DayOfWeek.FRIDAY to "Fri", DayOfWeek.SATURDAY to "Sat", DayOfWeek.SUNDAY to "Sun",
    )

    override fun date(time: Instant, tz: TimeZone) = time.toLocalDateTime(tz).let { "${monthDay(it)}, ${it.year}" }
    override fun monthDay(time: Instant, tz: TimeZone) = monthDay(time.toLocalDateTime(tz))
    private fun monthDay(t: LocalDateTime) = "${months[t.monthNumber - 1]} ${t.dayOfMonth}"
    override fun weekday(day: DayOfWeek) = days.getValue(day)
    override fun relative(time: Instant, now: Instant, tz: TimeZone) =
        relative(time, now, tz, "Just now", { "$it min ago" }, "Yesterday", { "${monthDay(it)}, ${it.year} ${DateTimes.format(it, "HH:mm")}" }) { t, sameYear ->
            if (sameYear) "${monthDay(t)}, ${DateTimes.format(t, "HH:mm")}" else "${monthDay(t)}, ${t.year}"
        }

    override fun count(n: Long): String {
        // 999,950 四舍五入会得到 1000K，所以分界点取进位后的值
        val (div, unit) = when (abs(n)) {
            in 0 until 1_000 -> return n.toString()
            in 1_000 until 999_950 -> 1_000.0 to "K"
            in 999_950 until 999_950_000 -> 1_000_000.0 to "M"
            else -> 1_000_000_000.0 to "B"
        }
        return Formats.trimZero((n / div).format(1)) + unit
    }
}

/** 相对时间的分段规则两种语言相同，只有文案不同 */
private fun relative(
    time: Instant,
    now: Instant,
    tz: TimeZone,
    justNow: String,
    minutesAgo: (Long) -> String,
    yesterday: String,
    future: (LocalDateTime) -> String,
    older: (LocalDateTime, sameYear: Boolean) -> String,
): String {
    val diff = now.toEpochMilliseconds() - time.toEpochMilliseconds()
    val t = time.toLocalDateTime(tz)
    val sameYear = t.year == now.toLocalDateTime(tz).year
    return when {
        diff < 0 -> future(t)
        diff < 60_000 -> justNow
        diff < 3_600_000 -> minutesAgo(diff / 60_000)
        else -> when (DateTimes.daysBetween(time, now, tz)) {
            0 -> DateTimes.format(t, "HH:mm")
            1 -> "$yesterday ${DateTimes.format(t, "HH:mm")}"
            else -> older(t, sameYear)
        }
    }
}
