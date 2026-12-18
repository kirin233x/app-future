package com.carai.app.android.module

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.carai.app.android.host.HostRuntime
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule

/**
 * 生物识别 Module（异步单次，androidx.biometric）。协议见 docs/modules/bridge.md。
 * 需要宿主页面是 FragmentActivity（AppCompatActivity 即可）。
 */
class KRBiometricModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        when (method) {
            "availability" -> ModuleSupport.reply(callback, availability())
            "authenticate" -> HostRuntime.runOnMain { authenticate(ModuleSupport.args(params).optString("reason", "验证身份"), callback) }
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun availability() = when (BiometricManager.from(appContext).canAuthenticate(BIOMETRIC_WEAK)) {
        // Android 无法区分指纹 / 人脸，统一报 other（有指纹硬件时报 fingerprint）
        BiometricManager.BIOMETRIC_SUCCESS -> ModuleSupport.ok("available" to true, "type" to type())
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> ModuleSupport.ok("available" to false, "type" to type(), "reason" to "not_enrolled")
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
            ModuleSupport.ok("available" to false, "type" to "none", "reason" to "not_supported")
        else -> ModuleSupport.ok("available" to false, "type" to type(), "reason" to "unknown")
    }

    private fun type() = if (appContext.packageManager.hasSystemFeature("android.hardware.fingerprint")) "fingerprint" else "other"

    private fun authenticate(reason: String, callback: ((Any?) -> Unit)?) {
        val activity = hostActivity as? FragmentActivity
        if (activity == null || BiometricManager.from(appContext).canAuthenticate(BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) {
            ModuleSupport.reply(callback, ModuleSupport.fail("not_available", "设备未开启生物识别"))
            return
        }
        var replied = false
        fun done(r: org.json.JSONObject) { if (!replied) { replied = true; ModuleSupport.reply(callback, r) } }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(ModuleSupport.ok())
            // 单次不匹配系统会让用户重试，不回调结果
            override fun onAuthenticationFailed() = Unit
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val code = when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> "cancelled"
                    BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "locked"
                    BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_HW_NOT_PRESENT, BiometricPrompt.ERROR_HW_UNAVAILABLE -> "not_available"
                    else -> "error"
                }
                done(ModuleSupport.fail(code, errString.toString()))
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(reason)
            .setNegativeButtonText("取消")
            .setAllowedAuthenticators(BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    companion object {
        const val MODULE_NAME = "KRBiometricModule"
    }
}
