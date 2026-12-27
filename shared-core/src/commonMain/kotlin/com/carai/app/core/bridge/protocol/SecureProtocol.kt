// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSecureModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object SecureProtocol {
    const val MODULE = "KRSecureModule"
    const val VERSION = 1

    fun get(native: NativeChannel, key: String): String =
        native.callSync(MODULE, "get", nativeArgs("key" to key))

    fun put(native: NativeChannel, key: String, value: String): String =
        native.callSync(MODULE, "put", nativeArgs("key" to key, "value" to value))

    fun remove(native: NativeChannel, key: String): String =
        native.callSync(MODULE, "remove", nativeArgs("key" to key))

    fun clear(native: NativeChannel): String =
        native.callSync(MODULE, "clear", "{}")
}
