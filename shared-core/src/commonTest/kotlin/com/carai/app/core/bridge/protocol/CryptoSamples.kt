// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRCryptoModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object CryptoSamples {
    const val AES_ENCRYPT_PARAMS = """{"mode": "gcm", "key": "a2V5", "iv": "aXY=", "data": "b2s="}"""
    const val AES_ENCRYPT = """{"ok": true, "data": "b2s="}"""
    const val AES_DECRYPT_PARAMS = """{"mode": "gcm", "key": "a2V5", "iv": "aXY=", "data": "b2s="}"""
    const val AES_DECRYPT = """{"ok": true, "data": "b2s="}"""
    const val RSA_ENCRYPT_PARAMS = """{"spki": "c3BraQ==", "pkcs1": "cGtjczE=", "data": "b2s="}"""
    const val RSA_ENCRYPT = """{"ok": true, "data": "b2s="}"""
    const val RANDOM_BYTES_PARAMS = """{"size": 2}"""
    const val RANDOM_BYTES = """{"ok": true, "data": "b2s="}"""

    fun channel() = FakeNativeChannel()
        .onSync("KRCryptoModule.aesEncrypt") { AES_ENCRYPT }
        .onSync("KRCryptoModule.aesDecrypt") { AES_DECRYPT }
        .onSync("KRCryptoModule.rsaEncrypt") { RSA_ENCRYPT }
        .onSync("KRCryptoModule.randomBytes") { RANDOM_BYTES }
}
