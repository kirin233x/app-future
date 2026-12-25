package com.carai.app.android.module

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.carai.app.android.DeepLinkActivity
import com.carai.app.android.R
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject

/**
 * 厂商推送 SDK（个推 / 极光 / 小米 / 华为 / FCM）的接入点，在 MainApplication 里 `KRPushModule.adapter = XxxPushAdapter()`：
 * - [register]：初始化 SDK 并取得令牌，只会在用户同意隐私协议后调用
 * - 收到透传消息要弹通知：调 [KRPushModule.show]
 * - 用户点了 SDK 弹的通知：调 `PageStack.openLink(context, link, "push")`
 */
interface PushAdapter {
    /** [onResult] 只调一次：成功 `(通道名, 令牌)`，失败 `(null, 原因)` */
    fun register(context: Context, onResult: (provider: String?, tokenOrError: String) -> Unit)
}

/** 通知与推送 Module。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRPushModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "register" -> {
                val sdk = adapter
                if (sdk == null) ModuleSupport.reply(callback, ModuleSupport.fail("not_configured", "未接入推送 SDK"))
                else HostRuntime.runOnMain {
                    sdk.register(appContext) { provider, value ->
                        ModuleSupport.reply(callback, if (provider != null) ModuleSupport.ok("provider" to provider, "token" to value) else ModuleSupport.fail("failed", value))
                    }
                }
            }
            "show" -> show(appContext, a)
            "cancel" -> NotificationManagerCompat.from(appContext).cancel(a.optString("id"), ID)
            "cancelAll" -> NotificationManagerCompat.from(appContext).cancelAll()
            // Android 没有统一的角标接口：多数桌面按未读通知数显示，厂商角标 SDK 可在这里接入
            "setBadge" -> Unit
            else -> return super.call(method, params, callback)
        }
        return null
    }

    companion object {
        const val MODULE_NAME = "KRPushModule"
        /** 同一条通知靠字符串 tag 区分，数字 id 固定 */
        private const val ID = 1
        private const val PROGRESS_TIMEOUT_MS = 30 * 60_000L
        @Volatile var adapter: PushAdapter? = null

        /** 共享层 NotifyChannel 的分类；没有通知权限时系统直接忽略 */
        fun show(context: Context, a: JSONObject) {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            ensureChannels(context)
            val channel = a.optString("channel", "service")
            val id = a.optString("id")
            val link = a.optString("link")
            val intent = if (link.isNotBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse(link), context, DeepLinkActivity::class.java).putExtra(DeepLinkActivity.EXTRA_SOURCE, "push")
            } else {
                context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val body = a.optString("body")
            val n = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setContentTitle(a.optString("title"))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(if (channel == "vehicle") NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(PendingIntent.getActivity(context, id.hashCode(), intent, flags))
                .setAutoCancel(true)
                .apply { if (a.has("progress")) showProgress(a.optInt("progress")) }
                .build()
            try {
                manager.notify(id, ID, n)
            } catch (_: SecurityException) {
                // 判断之后权限又被收回
            }
        }

        /** 正在进行的事：不能划走、更新时不响铃。App 被结束后没人再更新，过期自动消失 */
        private fun NotificationCompat.Builder.showProgress(value: Int) {
            setProgress(100, value, false)
            setOngoing(true)
            setAutoCancel(false)
            setOnlyAlertOnce(true)
            setTimeoutAfter(PROGRESS_TIMEOUT_MS)
        }

        private fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannels(
                listOf(
                    NotificationChannel("vehicle", context.getString(R.string.notify_vehicle), NotificationManager.IMPORTANCE_HIGH),
                    NotificationChannel("service", context.getString(R.string.notify_service), NotificationManager.IMPORTANCE_DEFAULT),
                    NotificationChannel("marketing", context.getString(R.string.notify_marketing), NotificationManager.IMPORTANCE_LOW),
                    NotificationChannel("progress", context.getString(R.string.notify_progress), NotificationManager.IMPORTANCE_LOW),
                ),
            )
        }
    }
}
