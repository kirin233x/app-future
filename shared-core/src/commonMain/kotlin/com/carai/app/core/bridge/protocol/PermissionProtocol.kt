// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRPermissionModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object PermissionProtocol {
    const val MODULE = "KRPermissionModule"
    const val VERSION = 1

    suspend fun status(channel: NativeChannel, permission: String): Status {
        val r = channel.await(MODULE, "status", nativeArgs("permission" to permission))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Status(r)
    }

    class Status(r: NativeResult) {
        val status: String = r.stringField("status")
    }

    /** 弹系统授权框，已经决定过的直接返回结果 */
    suspend fun request(channel: NativeChannel, permission: String): Request {
        val r = channel.await(MODULE, "request", nativeArgs("permission" to permission))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Request(r)
    }

    class Request(r: NativeResult) {
        val status: String = r.stringField("status")
    }

    fun openSettings(channel: NativeChannel) =
        channel.post(MODULE, "openSettings", "{}")
}
