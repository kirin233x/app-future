package com.carai.app.domain.vehicle

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Vehicle(
    val vin: String,
    val name: String,
    val model: String,
    val plate: String = "",
    val imageUrl: String = "",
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
    val updatedAtMillis: Long = 0,
)

/** 控车指令（SerialName 为接口字段）。新增指令加一项，UI 的按钮配置里引用即可 */
@Serializable
enum class ControlCommand(val label: String) {
    @SerialName("lock") LOCK("上锁"),
    @SerialName("unlock") UNLOCK("解锁"),
    @SerialName("ac_on") AC_ON("打开空调"),
    @SerialName("ac_off") AC_OFF("关闭空调"),
    @SerialName("window_open") WINDOW_OPEN("打开车窗"),
    @SerialName("window_close") WINDOW_CLOSE("关闭车窗"),
    @SerialName("trunk_open") TRUNK_OPEN("打开后备箱"),
    @SerialName("trunk_close") TRUNK_CLOSE("关闭后备箱"),
    @SerialName("find") FIND("寻车"),
}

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
