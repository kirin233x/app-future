package com.carai.app.uikit.bridge

import com.carai.app.core.crypto.AesMode
import com.carai.app.core.crypto.CipherService
import com.carai.app.core.crypto.CryptoException
import com.carai.app.core.crypto.Pem
import com.carai.app.core.util.Codec
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 加解密 Module（同步，数据一律 base64）。三端 KRCryptoModule：
 * Android javax.crypto / iOS CryptoKit + CommonCrypto + Security / 鸿蒙 cryptoFramework。
 *
 * | 方法 | 参数 | 返回 JSON |
 * |---|---|---|
 * | aesEncrypt | {mode:"gcm|cbc", key, iv, data} | {ok, data} — GCM 输出 = 密文‖16 字节 tag；CBC 用 PKCS7 |
 * | aesDecrypt | {mode, key, iv, data} | {ok, data} |
 * | rsaEncrypt | {spki, pkcs1, data} | {ok, data} — RSA/ECB/PKCS1Padding；iOS 用 pkcs1，其余用 spki |
 * | randomBytes | {size} | {ok, data} |
 *
 * 失败：`{ok:false, message}`。摘要（MD5/SHA/HMAC）是纯 Kotlin 实现（core/crypto/Digest），不走原生。
 */
class CryptoModule : BridgeModule() {
    override fun moduleName() = MODULE_NAME
    companion object { const val MODULE_NAME = "KRCryptoModule" }
}

class NativeCipherService : CipherService {
    private fun call(method: String, vararg p: Pair<String, Any?>): ByteArray {
        val m = KuiklyPlatform.module<CryptoModule>(CryptoModule.MODULE_NAME)
        val raw = m.callSync(method, jsonOf(*p))
        val r = runCatching { JSONObject(raw) }.getOrNull() ?: throw CryptoException("native crypto: bad response")
        if (!r.optBoolean("ok")) throw CryptoException(r.optString("message").ifBlank { "加解密失败" })
        return Codec.base64Decode(r.optString("data"))
    }

    private fun b64(b: ByteArray) = Codec.base64Encode(b)

    override fun aesEncrypt(mode: AesMode, key: ByteArray, iv: ByteArray, plain: ByteArray) =
        call("aesEncrypt", "mode" to mode.id, "key" to b64(key), "iv" to b64(iv), "data" to b64(plain))

    override fun aesDecrypt(mode: AesMode, key: ByteArray, iv: ByteArray, cipher: ByteArray) =
        call("aesDecrypt", "mode" to mode.id, "key" to b64(key), "iv" to b64(iv), "data" to b64(cipher))

    override fun rsaEncrypt(publicKey: ByteArray, plain: ByteArray) =
        call("rsaEncrypt", "spki" to b64(publicKey), "pkcs1" to b64(Pem.spkiToPkcs1(publicKey)), "data" to b64(plain))

    override fun randomBytes(size: Int) = call("randomBytes", "size" to size)
}
