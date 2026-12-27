// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRStorageModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs
import kotlinx.serialization.json.JsonArray

internal object StorageProtocol {
    const val MODULE = "KRStorageModule"
    const val VERSION = 1

    suspend fun usage(native: NativeChannel, dirs: List<Any?>): Usage {
        val r = native.await(MODULE, "usage", nativeArgs("dirs" to dirs))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Usage(r)
    }

    class Usage(r: NativeResult) {
        val image: Long = r.longField("image")
        val web: Long = r.longField("web")
        val dirs: JsonArray = r.arrayField("dirs")  // 和参数一一对应
        val app: Long = r.longField("app")  // App 的全部数据，不含安装包
        val free: Long = r.longField("free")  // 手机剩余空间
        val total: Long = r.longField("total")
    }

    object UsageErrors {
        const val IO = "io"  // 读写失败
    }

    /** 清空目录里的内容，保留目录 */
    suspend fun clean(native: NativeChannel, dirs: List<Any?>, olderThanMs: Long, image: Boolean, web: Boolean): Unit {
        val r = native.await(MODULE, "clean", nativeArgs("dirs" to dirs, "olderThanMs" to olderThanMs, "image" to image, "web" to web))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object CleanErrors {
        const val IO = "io"  // 读写失败
    }
}
