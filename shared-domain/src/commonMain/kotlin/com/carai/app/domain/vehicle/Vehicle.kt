package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.tr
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
enum class ControlCommand(internal val zh: String, private val en: String, private val warningZh: String? = null, private val warningEn: String = "") {
    @SerialName("lock") LOCK("上锁", "Lock"),
    @SerialName("unlock") UNLOCK("解锁", "Unlock", SAFE_ZH, SAFE_EN),
    @SerialName("ac_on") AC_ON("打开空调", "Turn on climate"),
    @SerialName("ac_off") AC_OFF("关闭空调", "Turn off climate"),
    @SerialName("window_open") WINDOW_OPEN("打开车窗", "Open windows", SAFE_ZH, SAFE_EN),
    @SerialName("window_close") WINDOW_CLOSE("关闭车窗", "Close windows"),
    @SerialName("trunk_open") TRUNK_OPEN("打开后备箱", "Open trunk", SAFE_ZH, SAFE_EN),
    @SerialName("trunk_close") TRUNK_CLOSE("关闭后备箱", "Close trunk"),
    @SerialName("find") FIND("寻车", "Find vehicle"),
    @SerialName("seat_heat_on") SEAT_HEAT_ON("打开座椅加热", "Turn on seat heating"),
    @SerialName("seat_heat_off") SEAT_HEAT_OFF("关闭座椅加热", "Turn off seat heating"),
    @SerialName("wheel_heat_on") WHEEL_HEAT_ON("打开方向盘加热", "Turn on wheel heating"),
    @SerialName("wheel_heat_off") WHEEL_HEAT_OFF("关闭方向盘加热", "Turn off wheel heating"),
    @SerialName("defrost_on") DEFROST_ON("打开除霜", "Turn on defrost"),
    @SerialName("defrost_off") DEFROST_OFF("关闭除霜", "Turn off defrost"),
    @SerialName("battery_preheat_on") BATTERY_PREHEAT_ON("打开电池预热", "Turn on battery preheat"),
    @SerialName("battery_preheat_off") BATTERY_PREHEAT_OFF("关闭电池预热", "Turn off battery preheat"),
    @SerialName("sentry_on") SENTRY_ON("打开哨兵模式", "Turn on Sentry Mode"),
    @SerialName("sentry_off") SENTRY_OFF("关闭哨兵模式", "Turn off Sentry Mode", "关闭后，有人靠近或碰撞车辆时不再录像和提醒", "It will no longer record or alert you when someone approaches or hits the vehicle"),
    @SerialName("pet_mode_on") PET_MODE_ON("打开宠物模式", "Turn on Pet Mode"),
    @SerialName("pet_mode_off") PET_MODE_OFF("关闭宠物模式", "Turn off Pet Mode", "关闭后空调会停止，请确认车里没有宠物", "Climate will stop. Make sure no pets are inside."),
    @SerialName("camp_mode_on") CAMP_MODE_ON("打开露营模式", "Turn on Camp Mode"),
    @SerialName("camp_mode_off") CAMP_MODE_OFF("关闭露营模式", "Turn off Camp Mode", "关闭后空调和车内供电会停止，请确认车里没有人休息", "Climate and cabin power will stop. Make sure no one is resting inside.");

    val label: String get() = tr(zh, en)
    val warning: String? get() = warningZh?.let { tr(it, warningEn) }
}

private const val SAFE_ZH = "请确认车辆周围环境安全"
private const val SAFE_EN = "Make sure the area around the vehicle is clear"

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
