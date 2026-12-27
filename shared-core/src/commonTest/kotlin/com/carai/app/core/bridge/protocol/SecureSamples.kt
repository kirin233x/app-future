// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSecureModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object SecureSamples {
    const val GET_PARAMS = """{"key": "token"}"""
    const val GET = """{"ok":true,"value":"abc"}"""
    const val PUT_PARAMS = """{"key": "token", "value": "abc"}"""
    const val PUT = """{"ok":true}"""
    const val REMOVE_PARAMS = """{"key": "token"}"""
    const val REMOVE = """{"ok":true}"""
    const val CLEAR_PARAMS = """{}"""
    const val CLEAR = """{"ok":true}"""

    fun channel() = FakeNativeChannel()
        .onSync("KRSecureModule.get") { GET }
        .onSync("KRSecureModule.put") { PUT }
        .onSync("KRSecureModule.remove") { REMOVE }
        .onSync("KRSecureModule.clear") { CLEAR }
}
