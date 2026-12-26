package com.carai.app.ui.common

import com.carai.app.core.i18n.tr
import kotlinx.datetime.LocalTime

/** 一天中的第几分钟 → 时刻，用于每天重复的时段设置 */
internal fun minuteToTime(minute: Int) = LocalTime(minute / 60 % 24, minute % 60)

internal fun minuteText(minute: Int) = minuteToTime(minute).let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }

/** 结束时间的文案，不晚于开始时间时是次日 */
internal fun endMinuteText(start: Int, end: Int) = if (end <= start) tr("次日 ${minuteText(end)}", "${minuteText(end)} next day") else minuteText(end)
