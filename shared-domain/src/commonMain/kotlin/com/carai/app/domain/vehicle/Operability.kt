package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n

enum class BlockedBy { ACCESS, UNSUPPORTED, NEEDS_UPDATE, DRIVING, LOW_BATTERY }

/** 现在不能执行的原因，[message] 直接给用户看 */
data class Blocked(val by: BlockedBy, val message: String)

/**
 * 这条指令现在能不能执行，能执行时为 null。按钮、助手、下发前的检查都用它，依次看：
 * 有没有授权 → 车有没有这个功能 → 车现在的情况允不允许。
 *
 * 车况过期或没有上报时不拦：手机判断不了的交给服务端和车，它们会再检查一遍。
 * 新增条件：在 [BlockedBy] 加一项，在 [condition] 加一条。
 */
fun Vehicle.blocked(command: ControlCommand, status: VehicleStatus?, nowMillis: Long): Blocked? =
    denial(SharePermission.CONTROL, nowMillis)?.let { Blocked(BlockedBy.ACCESS, it) }
        ?: unsupportedReason(command)?.let { Blocked(if (support(command) is Support.NeedsUpdate) BlockedBy.NEEDS_UPDATE else BlockedBy.UNSUPPORTED, it) }
        ?: status?.takeIf { it.vin == vin }?.condition(command, nowMillis)

private fun VehicleStatus.condition(command: ControlCommand, nowMillis: Long): Blocked? = when {
    command in PARKED_ONLY && driving && freshness(StatusPart.MOTION, nowMillis) == Freshness.LIVE ->
        Blocked(BlockedBy.DRIVING, i18n("vehicle_blocked_driving", command.label))
    command in POWER_HUNGRY && !charging && batteryPercent < MIN_BATTERY && freshness(StatusPart.ENERGY, nowMillis) == Freshness.LIVE ->
        Blocked(BlockedBy.LOW_BATTERY, i18n("vehicle_blocked_low_battery", MIN_BATTERY, command.label))
    else -> null
}

/** 能不能执行要看车况的指令。下发前车况不是最新的，先刷新再判断 */
internal val ControlCommand.dependsOnStatus: Boolean get() = this in PARKED_ONLY || this in POWER_HUNGRY

private const val MIN_BATTERY = 20

/** 行驶中不能做的 */
private val PARKED_ONLY = setOf(
    ControlCommand.UNLOCK, ControlCommand.TRUNK_OPEN, ControlCommand.TRUNK_CLOSE, ControlCommand.WINDOW_OPEN,
    ControlCommand.SENTRY_ON, ControlCommand.PET_MODE_ON, ControlCommand.CAMP_MODE_ON,
)

/** 会一直耗电的，电量低时不给开；充电时不限制，关闭永远可以 */
private val POWER_HUNGRY = setOf(ControlCommand.SENTRY_ON, ControlCommand.PET_MODE_ON, ControlCommand.CAMP_MODE_ON)
