package com.carai.app.domain.vehicle

/**
 * 不是每款车都有的功能。车辆接口的 [Vehicle.features] 给出支持哪些，[VehicleStatus.active] 给出哪些开着；
 * 不支持的不显示、助手会说明、也下发不了。新功能在这里加一项（连同两条 [ControlCommand]），
 * 控车页、助手、用车场景就都能用。
 * @param id 接口里的名字
 */
enum class VehicleFeature(
    val id: String,
    val label: String,
    val description: String,
    val on: ControlCommand,
    val off: ControlCommand,
    val group: FeatureGroup,
) {
    SEAT_HEAT("seat_heat", "座椅加热", "主副驾座椅", ControlCommand.SEAT_HEAT_ON, ControlCommand.SEAT_HEAT_OFF, FeatureGroup.COMFORT),
    WHEEL_HEAT("wheel_heat", "方向盘加热", "", ControlCommand.WHEEL_HEAT_ON, ControlCommand.WHEEL_HEAT_OFF, FeatureGroup.COMFORT),
    DEFROST("defrost", "除霜", "前后挡风玻璃和后视镜", ControlCommand.DEFROST_ON, ControlCommand.DEFROST_OFF, FeatureGroup.COMFORT),
    BATTERY_PREHEAT("battery_preheat", "电池预热", "快充前打开，充得更快", ControlCommand.BATTERY_PREHEAT_ON, ControlCommand.BATTERY_PREHEAT_OFF, FeatureGroup.COMFORT),
    SENTRY("sentry", "哨兵模式", "锁车后有人靠近或碰撞时录像并提醒，耗电会增加", ControlCommand.SENTRY_ON, ControlCommand.SENTRY_OFF, FeatureGroup.MODE),
    PET_MODE("pet_mode", "宠物模式", "锁车后空调保持开启，中控屏显示车内温度", ControlCommand.PET_MODE_ON, ControlCommand.PET_MODE_OFF, FeatureGroup.MODE),
    CAMP_MODE("camp_mode", "露营模式", "空调、灯光和车内供电保持开启", ControlCommand.CAMP_MODE_ON, ControlCommand.CAMP_MODE_OFF, FeatureGroup.MODE);

    companion object {
        fun of(command: ControlCommand): VehicleFeature? = entries.firstOrNull { it.on == command || it.off == command }
    }
}

/** 控车页里排在哪：[COMFORT] 是一排按钮，[MODE] 是带说明的开关 */
enum class FeatureGroup { COMFORT, MODE }

fun Vehicle.supports(feature: VehicleFeature): Boolean = feature.id in features

/** 门窗、空调这类每辆车都有的指令总是支持 */
fun Vehicle.supports(command: ControlCommand): Boolean = VehicleFeature.of(command)?.let { supports(it) } ?: true

fun VehicleStatus.isOn(feature: VehicleFeature): Boolean = feature.id in active
