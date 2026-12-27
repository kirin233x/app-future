package com.carai.app.domain.service

import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.ServerClock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

internal const val DEFAULT_ZONE = "UTC+08:00"

/**
 * 预约日期是**门店当地**的日期，和手机在哪个时区、手机时间准不准都没有关系：
 * 人在国外、手机时间调错了、页面开着过了零点，「最早明天」都按门店那边算。
 */
class StoreTime(private val clock: ServerClock) {
    /** [zone] 是服务端给的时区名；认不出时按北京时间 */
    fun today(zone: String): LocalDate =
        DateTimes.today(runCatching { TimeZone.of(zone) }.getOrElse { TimeZone.of(DEFAULT_ZONE) }, clock)

    fun earliest(zone: String): LocalDate = today(zone).plus(1, DateTimeUnit.DAY)
}
