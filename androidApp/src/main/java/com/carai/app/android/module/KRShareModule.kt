package com.carai.app.android.module

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 微信、微博、抖音、小红书等分享 SDK 的接入点，写好后加进 `KRShareModule.adapters`（docs/modules/share.md）。
 * SDK 的初始化写在 [KRSystemModule] 的 initSdk，由启动任务决定时机。
 */
interface ShareAdapter {
    /** 能分享的渠道 id（见共享层 ShareChannel），没装对应 App 时不要返回 */
    fun channels(context: Context): Set<String>

    /**
     * 参数同 bridge.md 的 share；`image` 是网络图片时要自己下载并压到 SDK 要求的大小。
     * 分享完调 [done]：null 表示成功，否则是 cancelled / failed。SDK 不告诉结果时按成功算，要保证一定会调。
     */
    fun share(activity: Activity, channel: String, content: JSONObject, done: (code: String?) -> Unit)
}

/** 分享 Module（异步单次）。协议见 docs/modules/bridge.md。系统分享面板内置，其他渠道由 [ShareAdapter] 提供 */
class KRShareModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        when (method) {
            "channels" -> {
                val ids = adapters.flatMap { it.channels(appContext) } + SYSTEM
                ModuleSupport.reply(callback, ModuleSupport.ok("channels" to JSONArray(ids)))
            }
            "share" -> share(ModuleSupport.args(params), callback)
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun share(a: JSONObject, callback: ((Any?) -> Unit)?) {
        val channel = a.optString("channel")
        val activity = hostActivity ?: return ModuleSupport.reply(callback, ModuleSupport.fail("failed", "页面未就绪"))
        if (channel == SYSTEM) {
            val result = runCatching { activity.startActivity(Intent.createChooser(systemIntent(activity, a), null)) }
            return ModuleSupport.reply(callback, result.fold({ ModuleSupport.ok() }, { ModuleSupport.fail("failed", it.message.orEmpty()) }))
        }
        val adapter = adapters.firstOrNull { channel in it.channels(activity) }
            ?: return ModuleSupport.reply(callback, ModuleSupport.fail("unsupported", "没有接入 $channel"))
        adapter.share(activity, channel, a) { code ->
            ModuleSupport.reply(callback, if (code == null) ModuleSupport.ok() else ModuleSupport.fail(code, "分享失败"))
        }
    }

    private fun systemIntent(ctx: Context, a: JSONObject): Intent {
        val send = Intent(Intent.ACTION_SEND)
        if (a.optString("type") == "image") {
            val file = File(a.optString("image"))
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            send.setType(if (file.extension == "png") "image/png" else "image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            send.clipData = ClipData.newRawUri(null, uri)
            return send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val title = a.optString("title")
        val text = listOf(title, a.optString("description"), a.optString("url")).filter { it.isNotBlank() }.joinToString("\n")
        return send.setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text)
    }

    companion object {
        const val MODULE_NAME = "KRShareModule"
        private const val SYSTEM = "system"
        val adapters = mutableListOf<ShareAdapter>()
    }
}
