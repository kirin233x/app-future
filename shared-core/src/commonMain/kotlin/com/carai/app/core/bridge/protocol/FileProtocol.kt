// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRFilesModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object FileProtocol {
    const val MODULE = "KRFilesModule"
    const val VERSION = 1

    fun cacheDir(native: NativeChannel): String =
        native.callSync(MODULE, "cacheDir", "{}")

    fun filesDir(native: NativeChannel): String =
        native.callSync(MODULE, "filesDir", "{}")

    fun exists(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "exists", nativeArgs("path" to path))

    fun readText(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "readText", nativeArgs("path" to path))

    /** 自动建父目录 */
    fun writeText(native: NativeChannel, path: String, text: String, append: Boolean): String =
        native.callSync(MODULE, "writeText", nativeArgs("path" to path, "text" to text, "append" to append))

    /** 目录递归删除 */
    fun delete(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "delete", nativeArgs("path" to path))

    /** 覆盖已有文件，自动建父目录 */
    fun move(native: NativeChannel, path: String, to: String): String =
        native.callSync(MODULE, "move", nativeArgs("path" to path, "to" to to))

    fun size(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "size", nativeArgs("path" to path))

    fun list(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "list", nativeArgs("path" to path))

    fun mkdirs(native: NativeChannel, path: String): String =
        native.callSync(MODULE, "mkdirs", nativeArgs("path" to path))
}
