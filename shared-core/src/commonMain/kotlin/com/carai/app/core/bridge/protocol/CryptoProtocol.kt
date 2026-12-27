// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRCryptoModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object CryptoProtocol {
    const val MODULE = "KRCryptoModule"
    const val VERSION = 1

    fun aesEncrypt(native: NativeChannel, mode: String, key: String, iv: String, data: String): String =
        native.callSync(MODULE, "aesEncrypt", nativeArgs("mode" to mode, "key" to key, "iv" to iv, "data" to data))

    fun aesDecrypt(native: NativeChannel, mode: String, key: String, iv: String, data: String): String =
        native.callSync(MODULE, "aesDecrypt", nativeArgs("mode" to mode, "key" to key, "iv" to iv, "data" to data))

    /** RSA/ECB/PKCS1Padding */
    fun rsaEncrypt(native: NativeChannel, spki: String, pkcs1: String, data: String): String =
        native.callSync(MODULE, "rsaEncrypt", nativeArgs("spki" to spki, "pkcs1" to pkcs1, "data" to data))

    fun randomBytes(native: NativeChannel, size: Int): String =
        native.callSync(MODULE, "randomBytes", nativeArgs("size" to size))
}
