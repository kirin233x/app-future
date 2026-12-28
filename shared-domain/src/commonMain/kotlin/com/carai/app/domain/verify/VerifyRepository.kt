package com.carai.app.domain.verify

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import kotlinx.serialization.Serializable

/** 要先验证本人的操作。新增操作在这里加一项，服务端对应的接口检查 [VerifyTicket] */
enum class SensitiveAction(val id: String) {
    /** 开通指纹验证本身 */
    ENABLE_BIOMETRIC("enable_biometric"),
    SHARE_VEHICLE("share_vehicle"),
    UNBIND_VEHICLE("unbind_vehicle"),
    PAY("pay"),
    DELETE_ACCOUNT("delete_account"),
}

/** 一次验证。[challenge] 是服务端生成的随机内容，只能用一次；[phone] 是脱敏的手机号 */
@Serializable
data class Verification(val id: String, val challenge: String, val phone: String = "")

/** 验证通过的凭证，短时间内有效、只能用一次，随敏感接口的请求头 [HEADER] 带上 */
@Serializable
data class VerifyTicket(val value: String, val expiresInSeconds: Int = 300) {
    val headers: Map<String, String> get() = mapOf(HEADER to value)

    companion object { const val HEADER = "X-Verify-Ticket" }
}

@Serializable
data class StartVerifyRequest(val action: String)

@Serializable
data class DeviceVerifyRequest(val keyId: String, val signature: String)

@Serializable
data class SmsVerifyRequest(val code: String)

/** [verificationId] 是刚用短信验证通过的那一次，证明是本人在开通 */
@Serializable
data class RegisterKeyRequest(val verificationId: String, val publicKey: String, val deviceName: String)

@Serializable
data class RegisteredKey(val keyId: String)

interface VerifyRepository {
    suspend fun start(action: SensitiveAction): AppResult<Verification>
    suspend fun sendSms(verificationId: String): AppResult<Unit>
    suspend fun verifySms(verificationId: String, code: String): AppResult<VerifyTicket>
    suspend fun verifyDevice(verificationId: String, request: DeviceVerifyRequest): AppResult<VerifyTicket>
    suspend fun registerKey(request: RegisterKeyRequest): AppResult<RegisteredKey>
    suspend fun removeKey(keyId: String): AppResult<Unit>
}

class RemoteVerifyRepository(private val http: HttpClient) : VerifyRepository {
    override suspend fun start(action: SensitiveAction) =
        http.post<ApiEnvelope<Verification>>("/verifications", jsonBody(StartVerifyRequest(action.id))).unwrap()

    override suspend fun sendSms(verificationId: String) = http.post<ApiEnvelope<Boolean>>("/verifications/$verificationId/sms").unwrap().map { }

    override suspend fun verifySms(verificationId: String, code: String) =
        http.post<ApiEnvelope<VerifyTicket>>("/verifications/$verificationId/sms/verify", jsonBody(SmsVerifyRequest(code))).unwrap()

    override suspend fun verifyDevice(verificationId: String, request: DeviceVerifyRequest) =
        http.post<ApiEnvelope<VerifyTicket>>("/verifications/$verificationId/device/verify", jsonBody(request)).unwrap()

    override suspend fun registerKey(request: RegisterKeyRequest) = http.post<ApiEnvelope<RegisteredKey>>("/device-keys", jsonBody(request)).unwrap()

    override suspend fun removeKey(keyId: String) = http.delete<ApiEnvelope<Boolean>>("/device-keys/$keyId").unwrap().map { }
}
