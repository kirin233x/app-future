package com.carai.app.android.module

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.WebSettings
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.carai.app.android.DeepLinkActivity
import com.carai.app.android.R
import com.carai.app.android.host.HostRuntime
import com.carai.app.android.host.PageStack
import com.carai.app.android.host.RouteActivity
import com.carai.app.android.host.SystemObserver
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/** 系统能力 Module（异步；openUrl / canOpenUrl / networkType 单次回调，observe 多次回调，其余只发不收）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRSystemModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        when (method) {
            "setStatusBarStyle" -> hostActivity?.runOnUiThread { setStatusBar(a.optBoolean("darkContent", true)) }
            "openAppSettings" -> KRPermissionModule.openAppSettings(hostActivity ?: appContext)
            "copyToClipboard" -> {
                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("text", a.optString("text")))
            }
            // 固定 post：两条通道（Kuikly 线程 / 主线程）发来的指令按到达顺序执行
            "navigate" -> HostRuntime.postToMain { PageStack.navigate(a) }
            "log" -> {
                val tag = a.optString("tag")
                val msg = a.optString("message")
                when (a.optString("level")) {
                    "error" -> Log.e(tag, msg)
                    "warn" -> Log.w(tag, msg)
                    "info" -> Log.i(tag, msg)
                    else -> Log.d(tag, msg)
                }
            }
            "dial" -> HostRuntime.runOnMain { start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${a.optString("phone")}"))) }
            "share" -> HostRuntime.runOnMain {
                val text = listOf(a.optString("text"), a.optString("url")).filter { it.isNotBlank() }.joinToString("\n")
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                if (a.optString("title").isNotBlank()) send.putExtra(Intent.EXTRA_SUBJECT, a.optString("title"))
                start(Intent.createChooser(send, a.optString("title").ifBlank { null }))
            }
            // 以下作用于当前页面的窗口，页面关闭后自然失效
            "setKeepScreenOn" -> windowFlag(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, a.optBoolean("on"))
            "setSecureScreen" -> windowFlag(WindowManager.LayoutParams.FLAG_SECURE, a.optBoolean("on"))
            "setBrightness" -> withActivity { act ->
                val value = a.optDouble("value", -1.0).toFloat()
                act.window.attributes = act.window.attributes.apply { screenBrightness = if (value < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else value }
            }
            "setOrientation" -> withActivity { act ->
                (act as? RouteActivity)?.lockOrientation(
                    when (a.optString("orientation")) {
                        "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        else -> null
                    },
                )
            }
            "vibrate" -> vibrate(a.optString("type", "light"))
            "canOpenUrl" -> ModuleSupport.reply(callback, ModuleSupport.ok("can" to canOpen(a.optString("url"))))
            "openUrl" -> HostRuntime.runOnMain {
                val url = a.optString("url")
                val opened = canOpen(url) && start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                ModuleSupport.reply(callback, ModuleSupport.ok("opened" to opened))
            }
            "networkType" -> ModuleSupport.reply(callback, ModuleSupport.ok("type" to SystemObserver.currentNetwork(appContext)))
            "setShortcuts" -> {
                val items = a.optJSONArray("items") ?: JSONArray()
                val done = runCatching { ShortcutManagerCompat.setDynamicShortcuts(appContext, List(items.length()) { shortcut(items.getJSONObject(it)) }) }.getOrDefault(false)
                ModuleSupport.reply(callback, if (done) ModuleSupport.ok() else ModuleSupport.fail("failed", "设置快捷方式失败"))
            }
            "initSdk" -> when (a.optString("id")) {
                // 只加载内核的代码，不创建网页，不占主线程
                "web_engine" -> thread { ModuleSupport.reply(callback, runCatching { WebSettings.getDefaultUserAgent(appContext) }.fold({ ModuleSupport.ok() }, { ModuleSupport.fail("failed", it.message.orEmpty()) })) }
                else -> ModuleSupport.reply(callback, ModuleSupport.fail("unsupported", "没有接入 ${a.optString("id")}"))
            }
            "canPinShortcut" -> ModuleSupport.reply(callback, ModuleSupport.ok("can" to ShortcutManagerCompat.isRequestPinShortcutSupported(appContext)))
            // 部分桌面会同步返回 true 却不弹窗（没有给「桌面快捷方式」权限），系统不提供查询办法
            "pinShortcut" -> {
                val asked = runCatching { ShortcutManagerCompat.requestPinShortcut(appContext, shortcut(a), null) }.getOrDefault(false)
                ModuleSupport.reply(callback, if (asked) ModuleSupport.ok() else ModuleSupport.fail("unsupported", "当前桌面不支持"))
            }
            // 多次回调 {event:"progress", network?, dark?, language?, fontScale?}
            "observe" -> SystemObserver.start { ModuleSupport.reply(callback, it) }
            "cancelObserve" -> SystemObserver.stop()
            else -> return super.call(method, params, callback)
        }
        return null
    }

    /** 点击后和外部链接一样经 DeepLinkActivity 走路由校验 */
    private fun shortcut(o: JSONObject) = ShortcutInfoCompat.Builder(appContext, o.getString("id"))
        .setShortLabel(o.getString("title"))
        .setIcon(IconCompat.createWithResource(appContext, R.mipmap.ic_launcher))
        .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(o.getString("link")), appContext, DeepLinkActivity::class.java))
        .build()

    private fun withActivity(block: (Activity) -> Unit) {
        // 先取页面再切线程：等切到主线程时前台可能已经是下一个页面
        val act = hostActivity ?: return
        act.runOnUiThread { block(act) }
    }

    private fun windowFlag(flag: Int, on: Boolean) = withActivity { if (on) it.window.addFlags(flag) else it.window.clearFlags(flag) }

    private fun start(intent: Intent): Boolean {
        val ctx = hostActivity ?: appContext
        if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }

    /** scheme 需要在 AndroidManifest 的 <queries> 里声明（Android 11+ 包可见性） */
    private fun canOpen(url: String): Boolean {
        if (url.isBlank()) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return appContext.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun vibrate(type: String) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (!vibrator.hasVibrator()) return
        val pattern = when (type) {
            "success" -> longArrayOf(0, 30, 60, 30)
            "warning" -> longArrayOf(0, 60, 80, 60)
            "error" -> longArrayOf(0, 80, 60, 80, 60, 80)
            "heavy" -> longArrayOf(0, 60)
            "medium" -> longArrayOf(0, 35)
            "selection" -> longArrayOf(0, 10)
            else -> longArrayOf(0, 20)
        }
        if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1)) else vibrator.vibrate(pattern, -1)
    }

    @Suppress("DEPRECATION")
    private fun setStatusBar(darkContent: Boolean) {
        val window = hostActivity?.window ?: return
        window.navigationBarColor = if (darkContent) 0xFFFFFFFF.toInt() else 0xFF1A1D23.toInt()
        val decor = window.decorView
        var flags = decor.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        flags = if (darkContent) flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        decor.systemUiVisibility = flags
    }

    companion object { const val MODULE_NAME = "KRSystemModule" }
}
