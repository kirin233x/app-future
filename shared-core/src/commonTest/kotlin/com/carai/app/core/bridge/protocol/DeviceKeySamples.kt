// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRDeviceKeyModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object DeviceKeySamples {
    const val CREATE_PARAMS = """{"alias": "login"}"""
    const val CREATE = """{"ok": true, "publicKey": "cHVi"}"""
    const val SIGN_PARAMS = """{"alias": "login", "data": "内容", "reason": "验证身份"}"""
    const val SIGN = """{"ok": true, "signature": "c2ln"}"""
    const val REMOVE_PARAMS = """{"alias": "login"}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRDeviceKeyModule.create") { _, emit -> emit(CREATE) }
        .onAsync("KRDeviceKeyModule.sign") { _, emit -> emit(SIGN) }
}
