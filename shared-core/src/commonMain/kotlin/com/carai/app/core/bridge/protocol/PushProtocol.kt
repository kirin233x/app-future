// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRPushModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object PushProtocol {
    const val MODULE = "KRPushModule"
    const val VERSION = 1

    suspend fun register(native: NativeChannel): Register {
        val r = native.await(MODULE, "register", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return Register(r)
    }

    class Register(r: NativeResult) {
        val provider: String = r.stringField("provider")
        val token: String = r.stringField("token")
    }

    object RegisterErrors {
        const val NOT_CONFIGURED = "not_configured"  // 没有接入推送 SDK
        const val FAILED = "failed"  // 获取失败
    }

    fun show(native: NativeChannel, id: String, title: String, body: String, channel: String, link: String? = null, progress: Int? = null) =
        native.post(MODULE, "show", nativeArgs("id" to id, "title" to title, "body" to body, "channel" to channel, "link" to link, "progress" to progress))

    fun cancel(native: NativeChannel, id: String) =
        native.post(MODULE, "cancel", nativeArgs("id" to id))

    fun cancelAll(native: NativeChannel) =
        native.post(MODULE, "cancelAll", "{}")

    fun setBadge(native: NativeChannel, count: Int) =
        native.post(MODULE, "setBadge", nativeArgs("count" to count))
}
