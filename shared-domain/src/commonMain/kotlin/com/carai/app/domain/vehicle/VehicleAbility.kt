package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n

/**
 * 一辆车能做什么。**服务端按车型、配置、车机系统版本算好**，放在 [Vehicle.features]；App 不自己维护车型表。
 * 没写在里面的一律当作不支持：新车型、老服务端都不会出现点了没反应的按钮。
 * 页面、助手、场景都只问 [Vehicle.support]，说法才一致。能开关的可选功能登记在 [VehicleFeature]，其余的在这里。
 * @param id 接口里的名字
 */
enum class VehicleAbility(val id: String, private val textId: String) {
    LOCK("lock", textId = "vehicle_ability_lock"),
    CLIMATE("climate", textId = "vehicle_ability_climate"),
    WINDOW("window", textId = "vehicle_ability_window"),
    TRUNK_OPEN("trunk_open", textId = "vehicle_ability_trunk_open"),
    /** 要有电动后备箱 */
    TRUNK_CLOSE("trunk_close", textId = "vehicle_ability_trunk_close"),
    FIND("find", textId = "vehicle_ability_find"),
    CHARGE_SETTINGS("charge_settings", textId = "vehicle_ability_charge_settings"),
    DESTINATION("destination", textId = "vehicle_ability_destination"),
    /** 允许这部手机在车旁边直接控车，见 [CommandChannel] */
    NEAR_CONTROL("near_control", textId = "vehicle_ability_near_control");

    val label: String get() = i18n(textId)
}

sealed interface Support {
    data object Yes : Support
    data object No : Support

    /** 硬件支持，车机系统升级到 [version] 后能用 */
    data class NeedsUpdate(val version: String) : Support
}

private fun Vehicle.support(id: String): Support = when {
    id in features -> Support.Yes
    else -> upgrades[id]?.let { Support.NeedsUpdate(it) } ?: Support.No
}

fun Vehicle.support(ability: VehicleAbility): Support = support(ability.id)
fun Vehicle.support(feature: VehicleFeature): Support = support(feature.id)
fun Vehicle.support(command: ControlCommand): Support = support(VehicleFeature.of(command)?.id ?: command.ability.id)

fun Vehicle.supports(ability: VehicleAbility): Boolean = support(ability) == Support.Yes
fun Vehicle.supports(feature: VehicleFeature): Boolean = support(feature) == Support.Yes
fun Vehicle.supports(command: ControlCommand): Boolean = support(command) == Support.Yes

/** 不能用的原因，能用时为 null。页面提示、助手回答都用这一句 */
internal fun Vehicle.unsupportedReason(command: ControlCommand): String? = reason(support(command), VehicleFeature.of(command)?.label ?: command.ability.label)
internal fun Vehicle.unsupportedReason(ability: VehicleAbility): String? = reason(support(ability), ability.label)

private fun reason(support: Support, label: String): String? = when (support) {
    Support.Yes -> null
    Support.No -> i18n("vehicle_feature_unsupported", label)
    is Support.NeedsUpdate -> i18n("vehicle_feature_needs_update", label, support.version)
}

/** 不在 [VehicleFeature] 里的指令各需要什么能力 */
private val ControlCommand.ability: VehicleAbility
    get() = when (this) {
        ControlCommand.LOCK, ControlCommand.UNLOCK -> VehicleAbility.LOCK
        ControlCommand.AC_ON, ControlCommand.AC_OFF -> VehicleAbility.CLIMATE
        ControlCommand.WINDOW_OPEN, ControlCommand.WINDOW_CLOSE -> VehicleAbility.WINDOW
        ControlCommand.TRUNK_OPEN -> VehicleAbility.TRUNK_OPEN
        ControlCommand.TRUNK_CLOSE -> VehicleAbility.TRUNK_CLOSE
        else -> VehicleAbility.FIND
    }
