package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Vehicle(
    val vin: String,
    val name: String,
    val model: String,
    val plate: String = "",
    val imageUrl: String = "",
    /** 现在能用的能力，取值见 [VehicleAbility.id] 和 [VehicleFeature.id]；不认识的忽略，没有的当作不支持 */
    val features: List<String> = emptyList(),
    /** 升级车机系统后才能用的：能力 → 需要的版本 */
    val upgrades: Map<String, String> = emptyMap(),
    /** 车机系统版本，升级后 [features] 会变 */
    val softwareVersion: String = "",
    /** 我是车主、家庭成员还是被授权的人，见 [VehicleRole]。后面三项只对不是车主的人有意义：[permissions] 见 [SharePermission.id]，[accessUntilMillis] 为 0 表示长期 */
    @Serializable(with = VehicleRole.Safe::class) val role: VehicleRole = VehicleRole.OWNER,
    val ownerName: String = "",
    val permissions: List<String> = emptyList(),
    val accessUntilMillis: Long = 0,
) {
    val borrowed: Boolean get() = role != VehicleRole.OWNER
}

@Serializable
data class TirePressure(val position: String, val kpa: Int, val normal: Boolean = true)

/** 车况快照。每一块先看 [freshness]：没有上报过的块，字段里只是默认值 */
@Serializable
data class VehicleStatus(
    val vin: String,
    val batteryPercent: Int,
    val rangeKm: Double,
    val odometerKm: Double,
    val charging: Boolean = false,
    val chargeMinutesLeft: Int = 0,
    val driving: Boolean = false,
    val locked: Boolean = true,
    val trunkOpen: Boolean = false,
    val windowsOpen: Boolean = false,
    val acOn: Boolean = false,
    val acTargetCelsius: Double = 24.0,
    val cabinCelsius: Double = 24.0,
    val tires: List<TirePressure> = emptyList(),
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    /** 位置误差（米），未知为 -1 */
    val locationAccuracy: Double = -1.0,
    val address: String = "",
    /** 开着的可选功能，取值见 [VehicleFeature.id] */
    val active: List<String> = emptyList(),
    /** 每一块是车什么时候上报的，见 [StatusPart.id]；没有的表示没报过 */
    val reported: Map<String, Long> = emptyMap(),
    /** 最近一次和车通信的时间 */
    val updatedAtMillis: Long = 0,
)

/**
 * 控车指令（SerialName 为接口字段）。新增指令加一项，UI 的按钮配置里引用即可；只有部分车型有的功能还要加到 [VehicleFeature]。
 * @param warning 不为 null 表示会影响人身或财产：按钮、助手、用车场景执行前都要给用户看这句话并验证身份
 */
@Serializable
enum class ControlCommand(internal val textId: String, private val warningTextId: String? = null) {
    @SerialName("lock") LOCK(textId = "control_command_lock"),
    @SerialName("unlock") UNLOCK(textId = "control_command_unlock", warningTextId = "control_command_safe_around"),
    @SerialName("ac_on") AC_ON(textId = "control_command_ac_on"),
    @SerialName("ac_off") AC_OFF(textId = "control_command_ac_off"),
    @SerialName("window_open") WINDOW_OPEN(textId = "control_command_window_open", warningTextId = "control_command_safe_around"),
    @SerialName("window_close") WINDOW_CLOSE(textId = "control_command_window_close"),
    @SerialName("trunk_open") TRUNK_OPEN(textId = "control_command_trunk_open", warningTextId = "control_command_safe_around"),
    @SerialName("trunk_close") TRUNK_CLOSE(textId = "control_command_trunk_close"),
    @SerialName("find") FIND(textId = "control_command_find"),
    @SerialName("seat_heat_on") SEAT_HEAT_ON(textId = "control_command_seat_heat_on"),
    @SerialName("seat_heat_off") SEAT_HEAT_OFF(textId = "control_command_seat_heat_off"),
    @SerialName("wheel_heat_on") WHEEL_HEAT_ON(textId = "control_command_wheel_heat_on"),
    @SerialName("wheel_heat_off") WHEEL_HEAT_OFF(textId = "control_command_wheel_heat_off"),
    @SerialName("defrost_on") DEFROST_ON(textId = "control_command_defrost_on"),
    @SerialName("defrost_off") DEFROST_OFF(textId = "control_command_defrost_off"),
    @SerialName("battery_preheat_on") BATTERY_PREHEAT_ON(textId = "control_command_battery_preheat_on"),
    @SerialName("battery_preheat_off") BATTERY_PREHEAT_OFF(textId = "control_command_battery_preheat_off"),
    @SerialName("sentry_on") SENTRY_ON(textId = "control_command_sentry_on"),
    @SerialName("sentry_off") SENTRY_OFF(textId = "control_command_sentry_off", warningTextId = "control_command_sentry_off_warning"),
    @SerialName("pet_mode_on") PET_MODE_ON(textId = "control_command_pet_mode_on"),
    @SerialName("pet_mode_off") PET_MODE_OFF(textId = "control_command_pet_mode_off", warningTextId = "control_command_pet_mode_off_warning"),
    @SerialName("camp_mode_on") CAMP_MODE_ON(textId = "control_command_camp_mode_on"),
    @SerialName("camp_mode_off") CAMP_MODE_OFF(textId = "control_command_camp_mode_off", warningTextId = "control_command_camp_mode_off_warning");

    val label: String get() = i18n(textId)
    val warning: String? get() = warningTextId?.let { i18n(it) }
}

@Serializable
data class ControlRequest(val command: ControlCommand, val temperature: Double? = null)

@Serializable
enum class CommandState {
    @SerialName("pending") PENDING,
    @SerialName("success") SUCCESS,
    @SerialName("failed") FAILED,
}

/** 指令是异步执行的：下发后拿到 [id]（等于受理了），再查询 [state] */
@Serializable
data class CommandTicket(val id: String, val state: CommandState = CommandState.PENDING, val message: String = "")

/**
 * 一条控车记录。[command] 为 null 表示这个版本还不认识的指令；[operator] 是谁、用什么操作的（服务端给出）；
 * [message] 是失败原因
 */
@Serializable
data class CommandRecord(
    val id: String,
    val command: ControlCommand? = null,
    val state: CommandState = CommandState.PENDING,
    val operator: String = "",
    val message: String = "",
    val createdAtMillis: Long = 0,
)

/** 我的车库。[loaded] = false 表示还没从服务端拿到列表（不能当成「没有车」） */
data class GarageState(
    val loaded: Boolean = false,
    val vehicles: List<Vehicle> = emptyList(),
    val currentVin: String? = null,
) {
    val current: Vehicle? get() = vehicles.firstOrNull { it.vin == currentVin } ?: vehicles.firstOrNull()
}
