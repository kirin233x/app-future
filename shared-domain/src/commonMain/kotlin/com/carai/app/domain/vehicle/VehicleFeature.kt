package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.tr

/**
 * 不是每款车都有的功能。车辆接口的 [Vehicle.features] 给出支持哪些，[VehicleStatus.active] 给出哪些开着；
 * 不支持的不显示、助手会说明、也下发不了。新功能在这里加一项（连同两条 [ControlCommand]），
 * 控车页、助手、用车场景就都能用。
 * @param id 接口里的名字
 */
enum class VehicleFeature(
    val id: String,
    internal val zh: String, private val en: String,
    private val descriptionZh: String, private val descriptionEn: String,
    val on: ControlCommand,
    val off: ControlCommand,
    val group: FeatureGroup,
) {
    SEAT_HEAT("seat_heat", "座椅加热", "Seat heat", "主副驾座椅", "Front seats", ControlCommand.SEAT_HEAT_ON, ControlCommand.SEAT_HEAT_OFF, FeatureGroup.COMFORT),
    WHEEL_HEAT("wheel_heat", "方向盘加热", "Wheel heat", "", "", ControlCommand.WHEEL_HEAT_ON, ControlCommand.WHEEL_HEAT_OFF, FeatureGroup.COMFORT),
    DEFROST("defrost", "除霜", "Defrost", "前后挡风玻璃和后视镜", "Windshield, rear window and mirrors", ControlCommand.DEFROST_ON, ControlCommand.DEFROST_OFF, FeatureGroup.COMFORT),
    BATTERY_PREHEAT("battery_preheat", "电池预热", "Preheat", "快充前打开，充得更快", "Warm the battery before fast charging to charge faster", ControlCommand.BATTERY_PREHEAT_ON, ControlCommand.BATTERY_PREHEAT_OFF, FeatureGroup.COMFORT),
    SENTRY("sentry", "哨兵模式", "Sentry Mode", "锁车后有人靠近或碰撞时录像并提醒，耗电会增加", "After locking, records and alerts you when someone approaches or hits the vehicle. Uses more battery.", ControlCommand.SENTRY_ON, ControlCommand.SENTRY_OFF, FeatureGroup.MODE),
    PET_MODE("pet_mode", "宠物模式", "Pet Mode", "锁车后空调保持开启，中控屏显示车内温度", "Keeps climate on after locking and shows the cabin temperature on the screen", ControlCommand.PET_MODE_ON, ControlCommand.PET_MODE_OFF, FeatureGroup.MODE),
    CAMP_MODE("camp_mode", "露营模式", "Camp Mode", "空调、灯光和车内供电保持开启", "Keeps climate, lights and cabin power on", ControlCommand.CAMP_MODE_ON, ControlCommand.CAMP_MODE_OFF, FeatureGroup.MODE);

    val label: String get() = tr(zh, en)
    val description: String get() = tr(descriptionZh, descriptionEn)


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
