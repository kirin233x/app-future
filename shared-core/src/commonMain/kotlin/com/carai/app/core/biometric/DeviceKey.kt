package com.carai.app.core.biometric

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/**
 * SPI：原生 KRDeviceKeyModule。设备密钥是系统安全硬件里的 EC P-256 密钥对：
 * 私钥拿不出来，每次签名都要当场验证指纹 / 面容；增删指纹后自动作废。
 * 服务端存公钥，下发一次性的随机内容让手机签名，就能确认「是这台手机，并且本人在操作」。
 *
 * 业务用 domain 的 `graph.verifier`，不直接用这里。
 */
interface DeviceKeyService {
    /** 新建密钥（同名的先删掉），返回公钥：X.509 SubjectPublicKeyInfo 的 Base64 */
    suspend fun create(alias: String): AppResult<String>

    /** 弹出指纹 / 面容验证，通过后对 [data] 签名（SHA256withECDSA，DER 的 Base64）。[reason] 显示在系统弹窗上 */
    suspend fun sign(alias: String, data: String, reason: String): AppResult<String>

    fun remove(alias: String)
}

/** 错误码，在 `AppError.Platform.code` 里 */
object DeviceKeyErrors {
    /** 密钥没有了或已作废（换了指纹、清了数据），要重新开通 */
    const val KEY_LOST = "key_lost"
    /** 没有录入指纹 / 面容，或手机不支持 */
    const val UNAVAILABLE = "not_available"
    /** 失败次数过多，暂时用不了 */
    const val LOCKED = "locked"

    internal fun of(code: String, message: String): AppError = when (code) {
        "cancelled" -> AppError.Cancelled()
        KEY_LOST -> AppError.Platform(code, i18n("core_device_key_lost"))
        UNAVAILABLE -> AppError.Platform(code, i18n("core_biometric_not_set_up"))
        LOCKED -> AppError.Platform(code, i18n("core_too_many_attempts"))
        "failed" -> AppError.Platform(code, i18n("core_not_verified"))
        else -> AppError.Platform(code, message.ifBlank { i18n("core_verification_failed") })
    }
}

/** 单测 / 预览：[error] 不为空时签名失败 */
class FakeDeviceKeyService(var error: String? = null) : DeviceKeyService {
    val keys = mutableSetOf<String>()
    val signed = mutableListOf<String>()

    override suspend fun create(alias: String): AppResult<String> {
        keys += alias
        return AppResult.Success("public:$alias")
    }

    override suspend fun sign(alias: String, data: String, reason: String): AppResult<String> {
        val code = error ?: DeviceKeyErrors.KEY_LOST.takeIf { alias !in keys }
        if (code != null) return AppResult.Failure(DeviceKeyErrors.of(code, ""))
        signed += data
        return AppResult.Success("signature:$alias")
    }

    override fun remove(alias: String) { keys -= alias }
}
