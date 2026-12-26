package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Vehicle(
    val vin: String,
    val name: String,
    val model: String,
    val plate: String = "",
    val imageUrl: String = "",
    /** 这款车支持哪些可选功能，取值见 [VehicleFeature.id]；不认识的忽略 */
    val features: List<String> = emptyList(),
    /** 别人授权给我用的车；[permissions] 见 [SharePermission.id]，[accessUntilMillis] 为 0 表示长期 */
    val borrowed: Boolean = false,
    val ownerName: String = "",
    val permissions: List<String> = emptyList(),
    val accessUntilMillis: Long = 0,
)

@Serializable
data class TirePressure(val position: String, val kpa: Int, val normal: Boolean = true)

/** 车况快照 */
@Serializable
data class VehicleStatus(
    val vin: String,
    val batteryPercent: Int,
    val rangeKm: Double,
    val odometerKm: Double,
    val charging: Boolean = false,
    val chargeMinutesLeft: Int = 0,
    val locked: Boolean = true,
    val trunkOpen: Boolean = false,
    val windowsOpen: Boolean = false,
    val acOn: Boolean = false,
    val acTargetCelsius: Double = 24.0,
    val cabinCelsius: Double = 24.0,
    val tires: List<TirePressure> = emptyList(),
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val address: String = "",
    /** 开着的可选功能，取值见 [VehicleFeature.id] */
    val active: List<String> = emptyList(),
    val updatedAtMillis: Long = 0,
)

/**
 * 控车指令（SerialName 为接口字段）。新增指令加一项，UI 的按钮配置里引用即可；只有部分车型有的功能还要加到 [VehicleFeature]。
 * @param warning 不为 null 表示会影响人身或财产：按钮、助手、用车场景执行前都要给用户看这句话并验证身份
 */
@Serializable
enum class ControlCommand(internal val text: LocalText, private val warningText: LocalText? = null) {
    @SerialName("lock") LOCK(text(zh = "上锁", en = "Lock")),
    @SerialName("unlock") UNLOCK(text(zh = "解锁", en = "Unlock"), safeAround),
    @SerialName("ac_on") AC_ON(text(zh = "打开空调", en = "Turn on climate")),
    @SerialName("ac_off") AC_OFF(text(zh = "关闭空调", en = "Turn off climate")),
    @SerialName("window_open") WINDOW_OPEN(text(zh = "打开车窗", en = "Open windows"), safeAround),
    @SerialName("window_close") WINDOW_CLOSE(text(zh = "关闭车窗", en = "Close windows")),
    @SerialName("trunk_open") TRUNK_OPEN(text(zh = "打开后备箱", en = "Open trunk"), safeAround),
    @SerialName("trunk_close") TRUNK_CLOSE(text(zh = "关闭后备箱", en = "Close trunk")),
    @SerialName("find") FIND(text(zh = "寻车", en = "Find vehicle")),
    @SerialName("seat_heat_on") SEAT_HEAT_ON(text(zh = "打开座椅加热", en = "Turn on seat heating")),
    @SerialName("seat_heat_off") SEAT_HEAT_OFF(text(zh = "关闭座椅加热", en = "Turn off seat heating")),
    @SerialName("wheel_heat_on") WHEEL_HEAT_ON(text(zh = "打开方向盘加热", en = "Turn on wheel heating")),
    @SerialName("wheel_heat_off") WHEEL_HEAT_OFF(text(zh = "关闭方向盘加热", en = "Turn off wheel heating")),
    @SerialName("defrost_on") DEFROST_ON(text(zh = "打开除霜", en = "Turn on defrost")),
    @SerialName("defrost_off") DEFROST_OFF(text(zh = "关闭除霜", en = "Turn off defrost")),
    @SerialName("battery_preheat_on") BATTERY_PREHEAT_ON(text(zh = "打开电池预热", en = "Turn on battery preheat")),
    @SerialName("battery_preheat_off") BATTERY_PREHEAT_OFF(text(zh = "关闭电池预热", en = "Turn off battery preheat")),
    @SerialName("sentry_on") SENTRY_ON(text(zh = "打开哨兵模式", en = "Turn on Sentry Mode")),
    @SerialName("sentry_off") SENTRY_OFF(text(zh = "关闭哨兵模式", en = "Turn off Sentry Mode"), text(zh = "关闭后，有人靠近或碰撞车辆时不再录像和提醒", en = "It will no longer record or alert you when someone approaches or hits the vehicle")),
    @SerialName("pet_mode_on") PET_MODE_ON(text(zh = "打开宠物模式", en = "Turn on Pet Mode")),
    @SerialName("pet_mode_off") PET_MODE_OFF(text(zh = "关闭宠物模式", en = "Turn off Pet Mode"), text(zh = "关闭后空调会停止，请确认车里没有宠物", en = "Climate will stop. Make sure no pets are inside.")),
    @SerialName("camp_mode_on") CAMP_MODE_ON(text(zh = "打开露营模式", en = "Turn on Camp Mode")),
    @SerialName("camp_mode_off") CAMP_MODE_OFF(text(zh = "关闭露营模式", en = "Turn off Camp Mode"), text(zh = "关闭后空调和车内供电会停止，请确认车里没有人休息", en = "Climate and cabin power will stop. Make sure no one is resting inside."));

    val label: String get() = text.value
    val warning: String? get() = warningText?.value
}

private val safeAround = text(zh = "请确认车辆周围环境安全", en = "Make sure the area around the vehicle is clear")

@Serializable
data class ControlRequest(val command: ControlCommand, val temperature: Double? = null)

@Serializable
enum class CommandState {
    @SerialName("pending") PENDING,
    @SerialName("success") SUCCESS,
    @SerialName("failed") FAILED,
}

/** 指令是异步执行的：下发后拿到 [id]，再查询 [state] */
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
