// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRKVModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object KvSamples {
    const val GET_PARAMS = """{"id": "settings", "key": "launchCount", "type": "int", "default": "0"}"""
    const val GET = """3"""
    const val PUT_PARAMS = """{"id": "settings", "key": "launchCount", "type": "int", "value": "4"}"""
    const val PUT = """"""
    const val CONTAINS_PARAMS = """{"id": "settings", "key": "launchCount"}"""
    const val CONTAINS = """1"""
    const val REMOVE_PARAMS = """{"id": "settings", "key": "launchCount"}"""
    const val REMOVE = """"""
    const val KEYS_PARAMS = """{"id": "settings"}"""
    const val KEYS = """["launchCount"]"""
    const val CLEAR_PARAMS = """{"id": "settings"}"""
    const val CLEAR = """"""

    fun channel() = FakeNativeChannel()
        .onSync("KRKVModule.get") { GET }
        .onSync("KRKVModule.put") { PUT }
        .onSync("KRKVModule.contains") { CONTAINS }
        .onSync("KRKVModule.remove") { REMOVE }
        .onSync("KRKVModule.keys") { KEYS }
        .onSync("KRKVModule.clear") { CLEAR }
}
