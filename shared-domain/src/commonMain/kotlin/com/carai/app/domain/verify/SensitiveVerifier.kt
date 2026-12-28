package com.carai.app.domain.verify

import com.carai.app.core.biometric.DeviceKeyErrors
import com.carai.app.core.biometric.DeviceKeyService
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.secure.SecureStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * 敏感操作前验证本人：开通了指纹验证就按一下指纹，没开通或指纹用不了时用短信验证码。
 * 页面里用 `rememberVerify(graph)`，它把下面的步骤串起来并处理界面；这里只有规则，不认识界面。
 *
 * 指纹验证的原理：服务端给一段一次性的随机内容，手机用安全硬件里的私钥签名（系统会要求按指纹），
 * 服务端用开通时登记的公钥核对。截获一次请求不能重放，换一台手机也签不出来。
 */
class SensitiveVerifier(
    private val repository: VerifyRepository,
    private val keys: DeviceKeyService,
    private val store: SecureStore,
    private val deviceName: () -> String,
    private val userId: Flow<String?>,
    private val currentUserId: () -> String?,
) {
    /** 开通状态变化时加一，让 [enabled] 重新读取 */
    private val changes = MutableStateFlow(0)

    /** 当前账号在这台手机上有没有开通指纹验证 */
    val enabled: Flow<Boolean> = combine(userId, changes) { id, _ -> id != null && store.get(storeKey(id)) != null }

    val isEnabled: Boolean get() = keyId() != null

    suspend fun start(action: SensitiveAction): AppResult<Verification> = repository.start(action)

    /** 弹出指纹 / 面容验证。[reason] 显示在系统弹窗上 */
    suspend fun byBiometric(action: SensitiveAction, verification: Verification, reason: String): AppResult<VerifyTicket> {
        val user = currentUserId()
        val id = keyId()
        if (user == null || id == null) return AppResult.Failure(AppError.Platform(DeviceKeyErrors.KEY_LOST, ""))
        val result = keys.sign(alias(user), signedText(action, verification), reason)
            .flatMap { repository.verifyDevice(verification.id, DeviceVerifyRequest(id, it)) }
        if (isKeyLost(result.errorOrNull())) forget(user)
        return result
    }

    suspend fun sendSms(verification: Verification): AppResult<Unit> = repository.sendSms(verification.id)

    suspend fun bySms(verification: Verification, code: String): AppResult<VerifyTicket> = repository.verifySms(verification.id, code)

    /** 开通指纹验证。[verification] 必须刚用短信验证通过 */
    suspend fun enable(verification: Verification): AppResult<Unit> {
        val user = currentUserId() ?: return AppResult.Failure(AppError.Unauthorized())
        val registered = keys.create(alias(user)).flatMap { repository.registerKey(RegisterKeyRequest(verification.id, it, deviceName())) }
        if (registered is AppResult.Success && store.put(storeKey(user), registered.value.keyId)) changes.value++
        else keys.remove(alias(user))
        return registered.map { }
    }

    /** 关闭。手机上的私钥先删掉，这样即使请求失败也不能再用 */
    suspend fun disable(): AppResult<Unit> {
        val user = currentUserId() ?: return AppResult.Success(Unit)
        val id = keyId() ?: return AppResult.Success(Unit)
        forget(user)
        return repository.removeKey(id)
    }

    private fun keyId(): String? = currentUserId()?.let { store.get(storeKey(it)) }

    /** 只删手机上的，不通知服务端 */
    internal fun forget(user: String) {
        keys.remove(alias(user))
        store.remove(storeKey(user))
        changes.value++
    }

    private fun isKeyLost(error: AppError?) =
        (error as? AppError.Platform)?.code == DeviceKeyErrors.KEY_LOST || (error as? AppError.Business)?.code == KEY_REVOKED

    companion object {
        /** 服务端不认识这个密钥（在别处被移除） */
        const val KEY_REVOKED = 40310

        /** 签名的内容带上操作本身，防止把一次验证挪去做别的操作。服务端按同样的格式拼接后核对 */
        fun signedText(action: SensitiveAction, v: Verification) = "${v.id}\n${action.id}\n${v.challenge}"

        private fun alias(user: String) = "verify.$user"
        private fun storeKey(user: String) = "device_key.$user"
    }
}
