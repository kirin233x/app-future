// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRBiometricModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object BiometricSamples {
    const val AVAILABILITY_PARAMS = """{}"""
    const val AVAILABILITY = """{"ok": true, "available": true, "type": "face", "reason": ""}"""
    const val AUTHENTICATE_PARAMS = """{"reason": "验证身份"}"""
    const val AUTHENTICATE = """{"ok": true}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRBiometricModule.availability") { _, emit -> emit(AVAILABILITY) }
        .onAsync("KRBiometricModule.authenticate") { _, emit -> emit(AUTHENTICATE) }
}
