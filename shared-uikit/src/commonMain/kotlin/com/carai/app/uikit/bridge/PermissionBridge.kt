package com.carai.app.uikit.bridge

import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.permission.PermissionStatus

/**
 * 权限 Module（异步）。三端 KRPermissionModule：
 * Android ActivityCompat / iOS AVFoundation·Photos·CoreLocation·UserNotifications / 鸿蒙 abilityAccessCtrl。
 *
 * | 方法 | 参数 | 回调 |
 * |---|---|---|
 * | status | {permission:"camera|microphone|location|photos|notifications"} | {ok:true, status} |
 * | request | {permission} | {ok:true, status} |
 * | openSettings | {} | 无 |
 *
 * status 取值：granted / denied / permanently_denied / not_determined / restricted
 */
class PermissionModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRPermissionModule" }
}

class NativePermissionService : PermissionService {
    private val m: PermissionModule get() = KuiklyPlatform.module(PermissionModule.MODULE_NAME)

    override suspend fun status(permission: Permission) = query("status", permission)
    override suspend fun request(permission: Permission) = query("request", permission)
    override fun openAppSettings() = m.post("openSettings")

    private suspend fun query(method: String, p: Permission): PermissionStatus {
        val r = m.call(method, jsonOf("permission" to p.id))
        return if (r.ok) PermissionStatus.of(r.data.optString("status")) else PermissionStatus.DENIED
    }
}
