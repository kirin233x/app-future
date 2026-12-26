package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.tr
import kotlinx.serialization.Serializable

/**
 * 充电设置，按车保存在服务端。
 * @param limitPercent 充到多少停止
 * @param startMinute 预约充电的开始时间（一天中的第几分钟）；[endMinute] 不晚于它时表示次日
 */
@Serializable
data class ChargeSettings(
    val limitPercent: Int = 90,
    val scheduled: Boolean = false,
    val startMinute: Int = 23 * 60,
    val endMinute: Int = 7 * 60,
) {
    /** 不合格时的提示，合格时为 null */
    fun error(): String? = when {
        limitPercent !in MIN_LIMIT..MAX_LIMIT -> tr("充电上限只能在 $MIN_LIMIT% 到 $MAX_LIMIT% 之间", "Charge limit must be between $MIN_LIMIT% and $MAX_LIMIT%")
        scheduled && startMinute == endMinute -> tr("开始和结束时间不能相同", "Start and end times can't be the same")
        else -> null
    }

    companion object {
        const val MIN_LIMIT = 50
        const val MAX_LIMIT = 100
    }
}
