package com.carai.app.android.module

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/**
 * 权限 Module。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * 申请结果由 KuiklyRenderActivity.onRequestPermissionsResult 转发到 [PermissionDispatcher]。
 */
class KRPermissionModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val permission = ModuleSupport.args(params).optString("permission")
        when (method) {
            "status" -> ModuleSupport.reply(callback, ModuleSupport.ok("status" to status(permission)))
            "request" -> request(permission, callback)
            "openSettings" -> openAppSettings(hostActivity ?: appContext)
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun systemPermissions(p: String): List<String> = when (p) {
        "camera" -> listOf(Manifest.permission.CAMERA)
        "microphone" -> listOf(Manifest.permission.RECORD_AUDIO)
        "location" -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        "photos" -> photoPermissions()
        "notifications" -> if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        else -> emptyList()
    }

    private fun status(p: String): String {
        val ctx = appContext
        if (p == "notifications" && Build.VERSION.SDK_INT < 33) {
            return if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) "granted" else "denied"
        }
        val perms = systemPermissions(p)
        if (perms.isEmpty()) return "denied"
        // 定位：粗略或精确任一授权即视为已授权。相册：Android 14 起可以只允许一部分照片，这时只有最后一项
        val granted = if (p == "location" || p == "photos") perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        else perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) return "granted"
        return if (PermissionDispatcher.wasRequested(ctx, p)) {
            val act = hostActivity
            if (act != null && perms.none { ActivityCompat.shouldShowRequestPermissionRationale(act, it) }) "permanently_denied" else "denied"
        } else "not_determined"
    }

    private fun request(p: String, callback: ((Any?) -> Unit)?) {
        val act = hostActivity
        val perms = systemPermissions(p)
        if (status(p) == "granted" || act == null || perms.isEmpty()) {
            ModuleSupport.reply(callback, ModuleSupport.ok("status" to status(p)))
            return
        }
        PermissionDispatcher.request(act, p, perms.toTypedArray()) {
            ModuleSupport.reply(callback, ModuleSupport.ok("status" to status(p)))
        }
    }

    companion object {
        const val MODULE_NAME = "KRPermissionModule"

        fun photoPermissions(): List<String> = when {
            Build.VERSION.SDK_INT >= 34 -> listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        fun openAppSettings(context: Context) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}

/** 把 Activity 的权限回调分发给发起申请的 Module */
object PermissionDispatcher {
    private var nextCode = 0x4B00
    private val pending = HashMap<Int, () -> Unit>()

    fun request(activity: Activity, logical: String, perms: Array<String>, onResult: () -> Unit) {
        val code = nextCode++
        if (nextCode > 0x4BFF) nextCode = 0x4B00
        pending[code] = onResult
        activity.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putBoolean(logical, true).apply()
        ActivityCompat.requestPermissions(activity, perms, code)
    }

    fun wasRequested(context: Context, logical: String) =
        context.getSharedPreferences(SP, Context.MODE_PRIVATE).getBoolean(logical, false)

    /** 在 Activity.onRequestPermissionsResult 里调用 */
    fun onResult(requestCode: Int) {
        pending.remove(requestCode)?.invoke()
    }

    private const val SP = "kr_permission_requested"
}
