package com.carai.app.android.module

import android.util.Base64
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 加解密 Module（javax.crypto，同步）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
class KRCryptoModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        return try {
            val out: ByteArray = when (method) {
                "aesEncrypt" -> aes(Cipher.ENCRYPT_MODE, a)
                "aesDecrypt" -> aes(Cipher.DECRYPT_MODE, a)
                "rsaEncrypt" -> {
                    val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(b64(a.optString("spki"))))
                    Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, key) }.doFinal(b64(a.optString("data")))
                }
                "randomBytes" -> ByteArray(a.optInt("size", 16)).also { SecureRandom().nextBytes(it) }
                else -> return super.call(method, params, callback)
            }
            JSONObject().put("ok", true).put("data", Base64.encodeToString(out, Base64.NO_WRAP)).toString()
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("message", e.message ?: e.javaClass.simpleName).toString()
        }
    }

    private fun aes(mode: Int, a: JSONObject): ByteArray {
        val key = SecretKeySpec(b64(a.optString("key")), "AES")
        val iv = b64(a.optString("iv"))
        val cipher = if (a.optString("mode") == "cbc") {
            Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(mode, key, IvParameterSpec(iv)) }
        } else {
            // GCM：输出 = 密文 ‖ 16 字节 tag（javax 默认即如此）
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, iv)) }
        }
        return cipher.doFinal(b64(a.optString("data")))
    }

    private fun b64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    companion object { const val MODULE_NAME = "KRCryptoModule" }
}
