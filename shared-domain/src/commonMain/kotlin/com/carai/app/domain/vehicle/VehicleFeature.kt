package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n


/**
 * 不是每款车都有的功能。车辆接口的 [Vehicle.features] 给出支持哪些，[VehicleStatus.active] 给出哪些开着；
 * 不支持的不显示、助手会说明、也下发不了。新功能在这里加一项（连同两条 [ControlCommand]），
 * 控车页、助手、用车场景就都能用。
 * @param id 接口里的名字
 */
enum class VehicleFeature(
    val id: String,
    internal val textId: String,
    private val descriptionTextId: String?,
    val on: ControlCommand,
    val off: ControlCommand,
    val group: FeatureGroup,
) {
    SEAT_HEAT("seat_heat", textId = "vehicle_feature_seat_heat", descriptionTextId = "vehicle_feature_seat_heat_description", ControlCommand.SEAT_HEAT_ON, ControlCommand.SEAT_HEAT_OFF, FeatureGroup.COMFORT),
    WHEEL_HEAT("wheel_heat", textId = "vehicle_feature_wheel_heat", descriptionTextId = null, ControlCommand.WHEEL_HEAT_ON, ControlCommand.WHEEL_HEAT_OFF, FeatureGroup.COMFORT),
    DEFROST("defrost", textId = "vehicle_feature_defrost", descriptionTextId = "vehicle_feature_defrost_description", ControlCommand.DEFROST_ON, ControlCommand.DEFROST_OFF, FeatureGroup.COMFORT),
    BATTERY_PREHEAT("battery_preheat", textId = "vehicle_feature_battery_preheat", descriptionTextId = "vehicle_feature_battery_preheat_description", ControlCommand.BATTERY_PREHEAT_ON, ControlCommand.BATTERY_PREHEAT_OFF, FeatureGroup.COMFORT),
    SENTRY("sentry", textId = "vehicle_feature_sentry", descriptionTextId = "vehicle_feature_sentry_description", ControlCommand.SENTRY_ON, ControlCommand.SENTRY_OFF, FeatureGroup.MODE),
    PET_MODE("pet_mode", textId = "vehicle_feature_pet_mode", descriptionTextId = "vehicle_feature_pet_mode_description", ControlCommand.PET_MODE_ON, ControlCommand.PET_MODE_OFF, FeatureGroup.MODE),
    CAMP_MODE("camp_mode", textId = "vehicle_feature_camp_mode", descriptionTextId = "vehicle_feature_camp_mode_description", ControlCommand.CAMP_MODE_ON, ControlCommand.CAMP_MODE_OFF, FeatureGroup.MODE);

    val label: String get() = i18n(textId)
    val description: String get() = descriptionTextId?.let { i18n(it) }.orEmpty()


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
