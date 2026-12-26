package com.carai.app.core.biometric

import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/** 设备支持的生物识别 */
enum class BiometricType(val id: String) {
    FINGERPRINT("fingerprint"), FACE("face"), OTHER("other"), NONE("none");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/**
 * 可用性。[reason]：`not_supported` 硬件不支持 / `not_enrolled` 未录入 / `locked` 失败次数过多被锁 / `unknown`
 */
data class BiometricAvailability(val available: Boolean, val type: BiometricType, val reason: String? = null)

/**
 * 认证结果码（原生统一返回）：`ok` / `cancelled`（用户取消）/ `failed`（不匹配）/ `locked` / `not_available` / `error`
 */
data class BiometricOutcome(val code: String, val message: String = "")

/** SPI：原生 KRBiometricModule（Android BiometricPrompt / iOS LocalAuthentication / 鸿蒙 UserAuthenticationKit） */
interface BiometricService {
    suspend fun availability(): BiometricAvailability
    suspend fun authenticate(reason: String): BiometricOutcome
}

/**
 * 业务门面：远程解锁、数字钥匙、修改控车密码等敏感操作前调用。
 * ```
 * biometric.authenticate("验证身份以解锁车辆").onSuccess { sendUnlock() }
 * ```
 * 不可用时（没录指纹 / 不支持）返回 `AppError.Platform("biometric_unavailable")`，业务可退回到控车密码。
 */
class BiometricAuth(private val service: BiometricService) {
    suspend fun availability(): BiometricAvailability =
        runCatching { service.availability() }.getOrElse { BiometricAvailability(false, BiometricType.NONE, "unknown") }

    /**
     * 有条件就验证：设备不支持或没有录入时直接成功，此时调用方自己的确认弹窗就是唯一的一次确认。
     * 失败次数过多被锁、状态不明时返回失败，不能当成「没有录入」放行。
     */
    suspend fun authenticateIfEnrolled(reason: String): AppResult<Unit> {
        val a = availability()
        return if (!a.available && a.reason in NOT_SET_UP) AppResult.Success(Unit) else authenticate(reason)
    }

    suspend fun authenticate(reason: String): AppResult<Unit> {
        val outcome = runCatching { service.authenticate(reason) }.getOrElse { BiometricOutcome("error", it.message ?: "") }
        return when (outcome.code) {
            "ok" -> AppResult.Success(Unit)
            "cancelled" -> AppResult.Failure(AppError.Cancelled())
            "failed" -> AppResult.Failure(AppError.Platform("biometric_failed", tr("验证未通过", "Verification failed")))
            "locked" -> AppResult.Failure(AppError.Platform("biometric_locked", tr("验证失败次数过多，请稍后再试", "Too many failed attempts. Try again later.")))
            "not_available" -> AppResult.Failure(AppError.Platform("biometric_unavailable", tr("设备未开启指纹或面容", "Fingerprint or face unlock isn't set up on this device")))
            else -> AppResult.Failure(AppError.Platform("biometric_error", outcome.message.ifBlank { tr("验证失败", "Verification failed") }))
        }
    }
}

private val NOT_SET_UP = setOf("not_supported", "not_enrolled")

/** 单测 / 预览 */
class FakeBiometricService(
    var availability: BiometricAvailability = BiometricAvailability(true, BiometricType.FINGERPRINT),
    var outcome: BiometricOutcome = BiometricOutcome("ok"),
) : BiometricService {
    val reasons = mutableListOf<String>()
    override suspend fun availability() = availability
    override suspend fun authenticate(reason: String): BiometricOutcome { reasons += reason; return outcome }
}
