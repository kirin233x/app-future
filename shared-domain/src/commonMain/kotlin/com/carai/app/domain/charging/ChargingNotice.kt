package com.carai.app.domain.charging

import com.carai.app.core.i18n.i18n
import com.carai.app.core.notify.LocalNotification
import com.carai.app.core.notify.Notifications
import com.carai.app.core.notify.NotifyChannel
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.contract.MessageApi
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.reportedAt
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 充电时在通知栏显示进度，充完或拔枪后收起。跟随通知设置里的「用车提醒」。
 *
 * 数据来自 [VehicleManager.status]：App 被系统结束后不会再更新，所以通知里写明更新时间，并且过一段时间自动消失。
 * 「充电完成」由服务端推送，不在这里提醒，否则会收到两条。
 */
class ChargingNotice(
    private val vehicles: VehicleManager,
    private val messages: MessageApi,
    private val notifications: Notifications,
    private val clock: AppClock,
) {
    /** 一直运行到协程取消 */
    suspend fun run() {
        combine(vehicles.status, messages.vehicleReminderEnabled) { s, enabled -> s?.takeIf { enabled && isLive(it) } }
            .distinctUntilChanged { a, b -> a?.vin == b?.vin && a?.batteryPercent == b?.batteryPercent && a?.chargeMinutesLeft == b?.chargeMinutesLeft }
            .collect { s -> if (s == null) notifications.cancel(ID) else notifications.show(notification(s)) }
    }

    /** 缓存里很久以前的「充电中」不算 */
    private fun isLive(s: VehicleStatus) = s.charging && clock.nowMillis() - (s.reportedAt(StatusPart.ENERGY) ?: 0) < STALE_MS

    private fun notification(s: VehicleStatus) = LocalNotification(
        ID, i18n("charging_charging_percent", s.batteryPercent), i18n("charging_charging_detail", s.chargeMinutesLeft, DateTimes.formatMillis(s.reportedAt(StatusPart.ENERGY) ?: 0, "HH:mm")),
        NotifyChannel.PROGRESS, "carai://home?tab=car", progress = s.batteryPercent,
    )

    companion object {
        const val ID = "charging"
        private const val STALE_MS = 30 * 60_000L
    }
}
