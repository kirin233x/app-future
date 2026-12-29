package com.carai.app.domain.vehicle

/** 车况里需要用户留意的情况。爱车页的提示气泡和助手都从这里取，不各自判断 */
enum class StatusAlert(val part: StatusPart) {
    TIRES(StatusPart.TIRES),
    BATTERY(StatusPart.ENERGY),
    DOORS(StatusPart.DOORS),
    WINDOWS(StatusPart.DOORS),
    TRUNK(StatusPart.DOORS),
}

/** 按重要程度排好。没有上报过的不算；过期的也在里面，显示时要带上时间（见 [freshness]） */
fun VehicleStatus.alerts(): List<StatusAlert> = StatusAlert.entries.filter { alert ->
    reportedAt(alert.part) != null && when (alert) {
        StatusAlert.TIRES -> tires.any { !it.normal }
        StatusAlert.BATTERY -> batteryPercent < LOW_BATTERY
        StatusAlert.DOORS -> !locked
        StatusAlert.WINDOWS -> windowsOpen
        StatusAlert.TRUNK -> trunkOpen
    }
}

internal const val LOW_BATTERY = 20
