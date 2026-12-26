package com.carai.app.core.permission

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/** 跨端统一的权限枚举；id 是三端原生模块使用的协议值 */
enum class Permission(val id: String, private val text: LocalText) {
    CAMERA("camera", text(zh = "相机", en = "Camera")),
    MICROPHONE("microphone", text(zh = "麦克风", en = "Microphone")),
    /** 使用期间定位（前台） */
    LOCATION("location", text(zh = "位置", en = "Location")),
    /** 相册读取。鸿蒙使用系统 Picker 无需授权，始终返回 GRANTED */
    PHOTOS("photos", text(zh = "相册", en = "Photos")),
    NOTIFICATIONS("notifications", text(zh = "通知", en = "Notifications")),
    ;

    val label: String get() = text.value


    companion object {
        fun of(id: String): Permission? = entries.firstOrNull { it.id == id }
    }
}

enum class PermissionStatus(val id: String) {
    GRANTED("granted"),
    /** 被拒绝，但还可以再次弹窗申请 */
    DENIED("denied"),
    /** 被拒绝且不再弹窗（Android 勾选不再询问 / iOS 已拒绝 / 鸿蒙二次拒绝），只能去系统设置 */
    PERMANENTLY_DENIED("permanently_denied"),
    /** 尚未申请过（iOS notDetermined；Android 首次） */
    NOT_DETERMINED("not_determined"),
    /** 受系统限制（家长控制、企业策略）或设备不支持 */
    RESTRICTED("restricted"),
    ;

    val isGranted: Boolean get() = this == GRANTED

    companion object {
        fun of(id: String): PermissionStatus = entries.firstOrNull { it.id == id } ?: DENIED
    }
}

/**
 * 权限能力（SPI），生产实现：uikit 的 NativePermissionService → 原生 KRPermissionModule。
 * 宿主需要在清单中声明权限：AndroidManifest / Info.plist（UsageDescription）/ module.json5。
 */
interface PermissionService {
    suspend fun status(permission: Permission): PermissionStatus
    suspend fun request(permission: Permission): PermissionStatus
    /** 打开本 App 的系统设置页 */
    fun openAppSettings()
}

/**
 * 权限门面。
 * ```
 * when (val r = permissions.require(Permission.CAMERA)) {
 *     is AppResult.Success -> openCamera()
 *     is AppResult.Failure -> if ((r.error as? AppError.PermissionDenied)?.permanent == true) showGoSettings()
 * }
 * ```
 */
class PermissionManager(private val service: PermissionService) {
    suspend fun status(permission: Permission): PermissionStatus = service.status(permission)

    suspend fun isGranted(permission: Permission): Boolean = service.status(permission).isGranted

    /** 已授权直接成功；否则发起申请；最终未授权返回 [AppError.PermissionDenied] */
    suspend fun require(permission: Permission): AppResult<Unit> {
        val current = service.status(permission)
        if (current.isGranted) return AppResult.Success(Unit)
        if (current == PermissionStatus.PERMANENTLY_DENIED || current == PermissionStatus.RESTRICTED) {
            return AppResult.Failure(AppError.PermissionDenied(permission.id, permanent = true))
        }
        val result = service.request(permission)
        return if (result.isGranted) {
            AppResult.Success(Unit)
        } else {
            AppResult.Failure(AppError.PermissionDenied(permission.id, permanent = result == PermissionStatus.PERMANENTLY_DENIED))
        }
    }

    /** 批量申请，返回每个权限的最终状态 */
    suspend fun requestAll(vararg permissions: Permission): Map<Permission, PermissionStatus> =
        permissions.associateWith { p -> service.status(p).takeIf { it.isGranted } ?: service.request(p) }

    fun openAppSettings() = service.openAppSettings()
}

/** 单测 / 预览用：状态可控 */
class FakePermissionService(
    val statuses: MutableMap<Permission, PermissionStatus> = mutableMapOf(),
    /** 申请时返回的结果 */
    var grantOnRequest: Boolean = true,
) : PermissionService {
    var settingsOpened = 0
        private set

    override suspend fun status(permission: Permission) = statuses[permission] ?: PermissionStatus.NOT_DETERMINED
    override suspend fun request(permission: Permission): PermissionStatus {
        val r = if (grantOnRequest) PermissionStatus.GRANTED else PermissionStatus.DENIED
        statuses[permission] = r
        return r
    }
    override fun openAppSettings() { settingsOpened++ }
}
