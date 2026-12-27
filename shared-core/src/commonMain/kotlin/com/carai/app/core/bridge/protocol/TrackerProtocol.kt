// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRTrackerModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object TrackerProtocol {
    const val MODULE = "KRTrackerModule"
    const val VERSION = 1

    fun track(native: NativeChannel, name: String, type: String, params: Map<String, Any?>, time: Long) =
        native.post(MODULE, "track", nativeArgs("name" to name, "type" to type, "params" to params, "time" to time))

    fun setUserId(native: NativeChannel, userId: String) =
        native.post(MODULE, "setUserId", nativeArgs("userId" to userId))

    fun setCommonParams(native: NativeChannel, params: Map<String, Any?>) =
        native.post(MODULE, "setCommonParams", nativeArgs("params" to params))

    fun flush(native: NativeChannel) =
        native.post(MODULE, "flush", "{}")

    /** 共享层捕获的异常转给崩溃 SDK，已脱敏，用户同意隐私协议后才调用 */
    fun crash(native: NativeChannel, kind: String, type: String, message: String, stack: String, context: Map<String, Any?>, time: Long) =
        native.post(MODULE, "crash", nativeArgs("kind" to kind, "type" to type, "message" to message, "stack" to stack, "context" to context, "time" to time))

    /** 哈希后的用户 id */
    fun setCrashUserId(native: NativeChannel, userId: String) =
        native.post(MODULE, "setCrashUserId", nativeArgs("userId" to userId))
}
