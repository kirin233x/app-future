package com.carai.app.android.module

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.concurrent.thread

/**
 * 设备密钥 Module（异步单次）。协议见 docs/modules/bridge.md。
 * 私钥在 Android Keystore 里，每次签名都要当场验证指纹 / 面容（要求系统认定为「强」的生物识别，部分手机的面容不算）。
 */
class KRDeviceKeyModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        val alias = a.optString("alias")
        when (method) {
            // 生成密钥可能要几百毫秒，不能占主线程
            "create" -> thread { ModuleSupport.reply(callback, create(alias)) }
            "sign" -> HostRuntime.runOnMain { sign(alias, a.optString("data"), a.optString("reason"), callback) }
            "remove" -> runCatching { store().deleteEntry(alias) }
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun create(alias: String): JSONObject {
        if (!strongBiometricReady()) return ModuleSupport.fail("not_available", "没有录入指纹或面容")
        return try {
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE)
            generator.initialize(spec)
            val key = generator.generateKeyPair().public
            ModuleSupport.ok("publicKey" to Base64.encodeToString(key.encoded, Base64.NO_WRAP))
        } catch (e: Exception) {
            ModuleSupport.fail("error", e.message.orEmpty())
        }
    }

    private fun sign(alias: String, data: String, reason: String, callback: ((Any?) -> Unit)?) {
        fun reply(r: JSONObject) = ModuleSupport.reply(callback, r)
        val activity = hostActivity as? FragmentActivity ?: return reply(ModuleSupport.fail("error", "页面未就绪"))
        val signature = try {
            val key = store().getKey(alias, null) as? PrivateKey ?: return reply(ModuleSupport.fail("key_lost", "密钥不存在"))
            Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            return reply(ModuleSupport.fail("key_lost", "指纹有变化"))
        } catch (e: Exception) {
            return reply(ModuleSupport.fail("error", e.message.orEmpty()))
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = reply(
                try {
                    val signer = result.cryptoObject!!.signature!!
                    signer.update(data.toByteArray())
                    ModuleSupport.ok("signature" to Base64.encodeToString(signer.sign(), Base64.NO_WRAP))
                } catch (e: Exception) {
                    ModuleSupport.fail("error", e.message.orEmpty())
                },
            )

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = reply(ModuleSupport.fail(KRBiometricModule.errorCode(errorCode), errString.toString()))
        })
        val info = BiometricPrompt.PromptInfo.Builder().setTitle(reason).setNegativeButtonText("取消").setAllowedAuthenticators(BIOMETRIC_STRONG).build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(signature))
    }

    private fun strongBiometricReady() = BiometricManager.from(appContext).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }

    companion object {
        const val MODULE_NAME = "KRDeviceKeyModule"
        private const val STORE = "AndroidKeyStore"
    }
}
