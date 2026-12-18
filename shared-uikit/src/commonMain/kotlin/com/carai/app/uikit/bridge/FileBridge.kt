package com.carai.app.uikit.bridge

import com.carai.app.core.storage.FileSystem
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray

/**
 * 沙盒文件 Module（同步）。三端：KRFileModule（Android java.io / iOS NSFileManager / 鸿蒙 @kit.CoreFileKit fileIo）。
 *
 * | 方法 | 参数 | 返回 |
 * |---|---|---|
 * | cacheDir / filesDir | - | 绝对路径 |
 * | exists | {path} | "1"/"0" |
 * | readText | {path} | 文本；不存在返回空串且 exists=0 |
 * | writeText | {path,text,append} | "1"/"0"（自动创建父目录） |
 * | delete | {path} | "1"/"0"（目录递归删除） |
 * | size | {path} | 字节数，不存在 "-1" |
 * | list | {path} | JSON 数组（文件名） |
 * | mkdirs | {path} | "1"/"0" |
 */
class FileModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRFileModule" }
}

class NativeFileSystem : FileSystem {
    private val m: FileModule get() = KuiklyPlatform.module(FileModule.MODULE_NAME)
    private fun call(method: String, vararg p: Pair<String, Any?>) = m.callSync(method, jsonOf(*p))

    override val cacheDir: String by lazy { call("cacheDir") }
    override val filesDir: String by lazy { call("filesDir") }
    override fun exists(path: String) = call("exists", "path" to path) == "1"
    override fun readText(path: String): String? = if (exists(path)) call("readText", "path" to path) else null
    override fun writeText(path: String, text: String, append: Boolean) =
        call("writeText", "path" to path, "text" to text, "append" to append) == "1"
    override fun delete(path: String) = call("delete", "path" to path) == "1"
    override fun size(path: String) = call("size", "path" to path).toLongOrNull() ?: -1L
    override fun list(dir: String): List<String> {
        val raw = call("list", "path" to dir)
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optString(it) }
    }
    override fun mkdirs(path: String) = call("mkdirs", "path" to path) == "1"
}
