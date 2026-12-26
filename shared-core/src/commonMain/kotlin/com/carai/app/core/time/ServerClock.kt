package com.carai.app.core.time

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.math.abs

/**
 * 服务器时间：手机时间 + 误差。误差由 `ServerTimeInterceptor` 从业务接口的响应头 `Date` 算出，没请求过时等于手机时间。
 * 需要和服务器对得上的地方用它（签名时间戳、活动倒计时）；界面上的「现在几点」、日志仍用 [AppClock]。
 */
class ServerClock(private val device: AppClock) : AppClock {
    /** 服务器比手机快多少毫秒 */
    var offsetMillis: Long = 0
        private set

    override fun now(): Instant = Instant.fromEpochMilliseconds(device.nowMillis() + offsetMillis)

    /** 用一次响应校准，返回误差变化了多少毫秒；[date] 是响应头 `Date`，[sentAt] / [receivedAt] 是手机时间 */
    internal fun calibrate(date: String, sentAt: Long, receivedAt: Long): Long {
        val server = parseHttpDate(date) ?: return 0
        // 请求太久，说不准服务器是在哪一刻写的 Date
        if (receivedAt - sentAt !in 0..MAX_ROUND_TRIP_MS) return 0
        // Date 只精确到秒，取这一秒的中间
        val offset = server + 500 - (sentAt + receivedAt) / 2
        val next = if (abs(offset) < PRECISION_MS) 0 else offset
        return abs(next - offsetMillis).also { offsetMillis = next }
    }

    companion object {
        private const val MAX_ROUND_TRIP_MS = 10_000L
        /** 误差小于它就当作准的，避免时间来回跳 */
        private const val PRECISION_MS = 2_000L
        private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        /** `Sun, 06 Nov 1994 08:49:37 GMT` → 毫秒；格式不对返回 null */
        internal fun parseHttpDate(text: String): Long? = runCatching {
            val (day, month, year, time) = text.substringAfter(',').trim().split(' ')
            val (h, m, s) = time.split(':').map { it.toInt() }
            LocalDateTime(year.toInt(), MONTHS.indexOf(month) + 1, day.toInt(), h, m, s).toInstant(TimeZone.UTC).toEpochMilliseconds()
        }.getOrNull()
    }
}
