package com.carai.app.core.time

/** 一段时长拆成的天 / 时 / 分 / 秒 / 十分之一秒 */
data class DurationParts(val days: Long, val hours: Int, val minutes: Int, val seconds: Int, val tenths: Int)

/** 倒计时 / 计时的纯计算：拆分、格式化、下一次刷新的等待时间 */
object Countdown {
    private const val SECOND = 1000L
    private const val MINUTE = 60 * SECOND
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** 负数按 0 处理 */
    fun split(millis: Long): DurationParts {
        val ms = millis.coerceAtLeast(0)
        return DurationParts(ms / DAY, (ms % DAY / HOUR).toInt(), (ms % HOUR / MINUTE).toInt(), (ms % MINUTE / SECOND).toInt(), (ms % SECOND / 100).toInt())
    }

    /**
     * 剩余时间向上取整到 [stepMs]：还剩 9.2 秒显示 10，只有真正到点才显示 0
     */
    fun ceil(remainingMs: Long, stepMs: Long = SECOND): Long =
        if (remainingMs <= 0) 0 else (remainingMs + stepMs - 1) / stepMs * stepMs

    /** 距离显示值下一次变化还有多久。按剩余时间对齐，避免 delay 误差累积造成跳秒 */
    fun nextTick(remainingMs: Long, stepMs: Long = SECOND): Long =
        if (remainingMs <= 0) 0 else (remainingMs % stepMs).let { if (it == 0L) stepMs else it }

    /**
     * 格式化时长。token：d 天、H 时、m 分、s 秒、S 十分之一秒，重复表示补零（HH → 09）；其余字符原样输出。
     * 没有写的大单位折算进最大的已写单位：2 小时用 "mm:ss" 得到 "120:00"。
     */
    fun format(millis: Long, pattern: String = "HH:mm:ss"): String {
        val ms = millis.coerceAtLeast(0)
        val top = "dHms".firstOrNull { it in pattern }
        fun value(token: Char): Long = when (token) {
            'd' -> ms / DAY
            'H' -> (if (token == top) ms else ms % DAY) / HOUR
            'm' -> (if (token == top) ms else ms % HOUR) / MINUTE
            's' -> (if (token == top) ms else ms % MINUTE) / SECOND
            else -> ms % SECOND / 100
        }
        val out = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            var len = 1
            if (c in "dHmsS") {
                while (i + len < pattern.length && pattern[i + len] == c) len++
                out.append(value(c).toString().padStart(len, '0'))
            } else {
                out.append(c)
            }
            i += len
        }
        return out.toString()
    }
}
