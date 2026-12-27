package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.SafeEnumSerializer

/**
 * 我和这辆车的关系，只影响怎么称呼。能做什么不看它：车主什么都能做，其他人一律看 [Vehicle.permissions] 和期限。
 * 以后多一种关系（例如车队）服务端直接下发即可，老版本当作 [GUEST]，不会多出权限。
 */
enum class VehicleRole(val id: String, private val textId: String) {
    OWNER("owner", textId = "vehicle_role_owner"),
    FAMILY("family", textId = "vehicle_role_family"),
    GUEST("guest", textId = "vehicle_role_guest");

    val label: String get() = i18n(textId)

    object Safe : SafeEnumSerializer<VehicleRole>("VehicleRole", entries, GUEST, { it.id })
}

/** 别人授权的车已经到期。车主自己的车不会到期 */
fun Vehicle.expired(nowMillis: Long): Boolean = borrowed && accessUntilMillis in 1..nowMillis

/**
 * 不能使用 [permission] 的原因，能用时为 null。页面显不显示、助手怎么回答、发请求前的检查都用它。
 * 只负责提前告诉用户，**最终由服务端决定**：服务端说没有权限时 [VehicleManager] 会重新拉车库。
 */
fun Vehicle.denial(permission: SharePermission, nowMillis: Long): String? = when {
    !borrowed -> null
    expired(nowMillis) -> i18n("vehicle_access_expired")
    permission.id !in permissions -> i18n("vehicle_not_permitted", permission.label)
    else -> null
}

fun Vehicle.allows(permission: SharePermission, nowMillis: Long): Boolean = denial(permission, nowMillis) == null

/** 只有车主能做的事（升级系统、授权给别人）：不能做的原因 */
fun Vehicle.ownerDenial(): String? = if (borrowed) i18n("vehicle_owner_only") else null

/** 服务端用这个错误码表示授权被收回或到期 */
internal const val ACCESS_DENIED = 40301
