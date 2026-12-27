// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRShareModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs
import kotlinx.serialization.json.JsonArray

internal object ShareProtocol {
    const val MODULE = "KRShareModule"
    const val VERSION = 1

    suspend fun channels(native: NativeChannel): Channels {
        val r = native.await(MODULE, "channels", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return Channels(r)
    }

    class Channels(r: NativeResult) {
        val channels: JsonArray = r.arrayField("channels")  // 接了 SDK 并且装了对应 App 的，一定有 system
    }

    suspend fun share(native: NativeChannel, channel: String, type: String, image: String, title: String, description: String? = null, url: String? = null): Unit {
        val r = native.await(MODULE, "share", nativeArgs("channel" to channel, "type" to type, "image" to image, "title" to title, "description" to description, "url" to url))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object ShareErrors {
        const val UNSUPPORTED = "unsupported"  // 没有接入这个渠道
        const val CANCELLED = "cancelled"  // 用户取消
        const val FAILED = "failed"  // 其他错误
    }
}
