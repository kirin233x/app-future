// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRKVModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object KvProtocol {
    const val MODULE = "KRKVModule"
    const val VERSION = 1

    /** 按 type 读取；没有这个键或读不出来返回 default */
    fun get(channel: NativeChannel, id: String, key: String, type: String, default: String): String =
        channel.callSync(MODULE, "get", nativeArgs("id" to id, "key" to key, "type" to type, "default" to default))

    fun put(channel: NativeChannel, id: String, key: String, type: String, value: String): String =
        channel.callSync(MODULE, "put", nativeArgs("id" to id, "key" to key, "type" to type, "value" to value))

    fun contains(channel: NativeChannel, id: String, key: String): String =
        channel.callSync(MODULE, "contains", nativeArgs("id" to id, "key" to key))

    fun remove(channel: NativeChannel, id: String, key: String): String =
        channel.callSync(MODULE, "remove", nativeArgs("id" to id, "key" to key))

    fun keys(channel: NativeChannel, id: String): String =
        channel.callSync(MODULE, "keys", nativeArgs("id" to id))

    fun clear(channel: NativeChannel, id: String): String =
        channel.callSync(MODULE, "clear", nativeArgs("id" to id))
}
