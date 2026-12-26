package com.carai.app.android.module

import android.content.Context
import android.os.StatFs
import android.webkit.WebView
import com.bumptech.glide.Glide
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** 存储统计与清理 Module（异步单次）。协议见 docs/modules/bridge.md。遍历目录在后台线程做 */
class KRStorageModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        val ctx = appContext.applicationContext
        val task: () -> JSONObject = when (method) {
            "usage" -> { { usage(ctx, a.dirs()) } }
            "clean" -> { { clean(ctx, a) } }
            else -> return super.call(method, params, callback)
        }
        executor.execute {
            ModuleSupport.reply(callback, runCatching(task).getOrElse { ModuleSupport.fail("io", it.message ?: it.javaClass.simpleName) })
        }
        return null
    }

    private fun usage(ctx: Context, dirs: List<File>): JSONObject {
        val disk = StatFs(ctx.filesDir.absolutePath)
        val app = size(File(ctx.applicationInfo.dataDir)) + (ctx.externalCacheDir?.let(::size) ?: 0) + (ctx.getExternalFilesDir(null)?.let(::size) ?: 0)
        return ModuleSupport.ok(
            "image" to (Glide.getPhotoCacheDir(ctx)?.let(::size) ?: 0L), "web" to size(webCache(ctx)),
            "dirs" to JSONArray(dirs.map(::size)), "app" to app, "free" to disk.availableBytes, "total" to disk.totalBytes,
        )
    }

    private fun clean(ctx: Context, a: JSONObject): JSONObject {
        val limit = a.optLong("olderThanMs")
        val before = System.currentTimeMillis() - limit
        a.dirs().forEach { dir ->
            dir.listFiles()?.forEach { if (limit <= 0 || it.lastModified() < before) it.deleteRecursively() }
        }
        if (a.optBoolean("image")) {
            Glide.get(ctx).clearDiskCache()
            HostRuntime.runOnMain { Glide.get(ctx).clearMemory() }
        }
        if (a.optBoolean("web")) {
            // 网页内核正在用的缓存由它自己清，剩下的文件直接删
            HostRuntime.runOnMain { runCatching { WebView(ctx).apply { clearCache(true) }.destroy() } }
            webCache(ctx).deleteRecursively()
        }
        return ModuleSupport.ok()
    }

    private fun webCache(ctx: Context) = File(ctx.cacheDir, "WebView")
    private fun size(file: File): Long = file.walkTopDown().sumOf { if (it.isFile) it.length() else 0L }
    private fun JSONObject.dirs() = optJSONArray("dirs").let { list -> List(list?.length() ?: 0) { File(list!!.getString(it)) } }

    companion object {
        const val MODULE_NAME = "KRStorageModule"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
