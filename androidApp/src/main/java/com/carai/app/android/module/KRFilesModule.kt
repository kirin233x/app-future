package com.carai.app.android.module

import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import java.io.File

/** 沙盒文件 Module（同步）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRFilesModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val args = ModuleSupport.args(params)
        val file = File(args.optString("path"))
        return try {
            when (method) {
                "cacheDir" -> appContext.cacheDir.absolutePath
                "filesDir" -> appContext.filesDir.absolutePath
                "exists" -> if (file.exists()) "1" else "0"
                "readText" -> if (file.isFile) file.readText() else ""
                "writeText" -> {
                    file.parentFile?.mkdirs()
                    if (args.optBoolean("append")) file.appendText(args.optString("text")) else file.writeText(args.optString("text"))
                    "1"
                }
                "delete" -> if (file.deleteRecursively()) "1" else "0"
                "move" -> {
                    val to = File(args.optString("to"))
                    to.parentFile?.mkdirs()
                    if (file.renameTo(to)) "1" else "0"
                }
                "size" -> if (file.exists()) file.length().toString() else "-1"
                "list" -> JSONArray((file.list() ?: emptyArray()).sorted()).toString()
                "mkdirs" -> if (file.isDirectory || file.mkdirs()) "1" else "0"
                else -> super.call(method, params, callback)
            }
        } catch (e: Exception) {
            if (method == "size") "-1" else if (method == "readText" || method == "list") "" else "0"
        }
    }

    companion object { const val MODULE_NAME = "KRFilesModule" }
}
