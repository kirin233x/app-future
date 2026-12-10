package com.carai.app.domain.genui.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.addJsonObject

/** 车况 mock 数据组 */
enum class VehicleScenario(val label: String) {
    NORMAL("正常"),
    LOW_BATTERY("电量低"),
    TIRE_LOW("胎压低"),
}

data class ControlOutcome(val success: Boolean, val message: String)

/**
 * 所有后端接口的 mock。车控会修改内存中的车辆状态。
 */
class MockVehicleBackend(scenario: VehicleScenario = VehicleScenario.NORMAL) {
    var scenario: VehicleScenario = scenario
        set(value) {
            field = value
            resetState()
        }

    /** 设置里的「模拟车控失败」 */
    var simulateControlFailure: Boolean = false

    private var acOn = false
    private var locked = true
    private var trunkOpen = false
    private var engineOn = false

    /** 车辆是否处于休眠（休眠时车控需要先唤醒） */
    var asleep = true
        private set

    private fun resetState() {
        acOn = false; locked = true; trunkOpen = false; engineOn = false; asleep = true
    }

    fun call(tool: String, args: JsonObject): JsonObject = when (tool) {
        ToolRegistry.GET_VEHICLE_STATUS -> vehicleStatus()
        ToolRegistry.SEARCH_CHARGING_STATIONS -> chargingStations()
        ToolRegistry.VEHICLE_CONTROL -> buildJsonObject {
            // 模型侧的 vehicle_control 调用不直接执行，交给客户端 VehicleControlPanel
            val cmd = ToolRegistry.command(args)
            put("status", "handed_to_client")
            put("command", cmd?.id ?: "unknown")
            put("label", cmd?.label ?: "未知指令")
            put("requires_confirmation", cmd?.risk != Risk.LOW)
            put("note", "指令尚未执行。请在回复中放置 VehicleControlPanel，props.command 设为该指令，由客户端执行。")
        }
        else -> buildJsonObject { put("error", "unknown tool: $tool") }
    }

    fun vehicleStatus(): JsonObject {
        val battery = if (scenario == VehicleScenario.LOW_BATTERY) 18 else 76
        val range = if (scenario == VehicleScenario.LOW_BATTERY) 62 else 412
        val rearLeft = if (scenario == VehicleScenario.TIRE_LOW) 182 else 248
        return buildJsonObject {
            put("battery_pct", battery)
            put("range_km", range)
            put("charging", false)
            put("odometer_km", 12890)
            putJsonObject("tires") {
                put("unit", "kPa")
                put("recommended_kpa", 250)
                tire("front_left", "左前", 251)
                tire("front_right", "右前", 249)
                tire("rear_left", "左后", rearLeft)
                tire("rear_right", "右后", 250)
            }
            putJsonObject("doors") {
                put("locked", locked)
                put("all_closed", true)
                put("trunk_open", trunkOpen)
                put("summary", if (locked) "车门已上锁" else "车门未上锁")
            }
            putJsonObject("windows") {
                put("all_closed", true)
                put("summary", "车窗已关闭")
            }
            putJsonObject("ac") {
                put("on", acOn)
                put("cabin_temp_c", 31)
                put("target_temp_c", 22)
                put("summary", if (acOn) "空调运行中" else "空调已关闭")
            }
            putJsonArray("alerts") {
                if (scenario == VehicleScenario.LOW_BATTERY) addJsonObject {
                    put("level", "danger")
                    put("text", "电量仅剩 $battery%，续航约 $range km，建议尽快充电")
                }
                if (scenario == VehicleScenario.TIRE_LOW) addJsonObject {
                    put("level", "warning")
                    put("text", "左后轮胎压偏低（$rearLeft kPa，建议 250 kPa）")
                }
            }
            put("alert_count", if (scenario == VehicleScenario.NORMAL) 0 else 1)
            put("summary", when (scenario) {
                VehicleScenario.NORMAL -> "车辆状态良好"
                VehicleScenario.LOW_BATTERY -> "电量低，请尽快充电"
                VehicleScenario.TIRE_LOW -> "左后轮胎压偏低"
            })
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.tire(key: String, name: String, kpa: Int) {
        putJsonObject(key) {
            put("name", name)
            put("pressure_kpa", kpa)
            put("status", if (kpa < 220) "low" else "normal")
        }
    }

    fun chargingStations(): JsonObject = buildJsonObject {
        putJsonArray("stations") {
            station("科技园超充站", 1.2, 3, 8, 1.35, "快充")
            station("万象城地下停车场充电站", 2.6, 0, 12, 1.58, "快充")
            station("滨海大道公交场站", 3.4, 6, 10, 1.12, "快充")
            station("海岸城慢充站", 4.1, 2, 6, 0.98, "慢充")
        }
        put("count", 4)
        put("nearest_name", "科技园超充站")
        put("nearest_distance_km", 1.2)
    }

    private fun kotlinx.serialization.json.JsonArrayBuilder.station(
        name: String, distance: Double, free: Int, total: Int, price: Double, type: String,
    ) = addJsonObject {
        put("name", name)
        put("distance_km", distance)
        put("free", free)
        put("total", total)
        put("price_per_kwh", price)
        put("type", type)
        put("status", if (free == 0) "full" else "available")
        put("level", if (free == 0) "danger" else if (free <= 2) "warning" else "normal")
    }

    /** 真正执行一条车控指令（由 VehicleControlPanel 的状态机调用） */
    fun executeControl(commandId: String): ControlOutcome {
        asleep = false
        val cmd = ToolRegistry.commandById(commandId)
            ?: return ControlOutcome(false, "不支持的指令：$commandId")
        if (simulateControlFailure) return ControlOutcome(false, "${cmd.label}失败：车辆响应超时，请稍后重试")
        when (cmd.id) {
            "ac_on" -> acOn = true
            "lock" -> locked = true
            "unlock" -> locked = false
            "open_trunk" -> trunkOpen = true
            "remote_start" -> engineOn = true
        }
        return ControlOutcome(true, "${cmd.label}成功")
    }
}
