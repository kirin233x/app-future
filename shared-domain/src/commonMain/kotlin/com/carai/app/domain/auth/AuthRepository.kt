package com.carai.app.domain.auth

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.json.jsonBody
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.serialization.Serializable

@Serializable
data class SmsCodeRequest(val phone: String)

@Serializable
data class LoginRequest(val phone: String, val code: String)

@Serializable
data class LoginResponse(
    val token: String,
    val refreshToken: String = "",
    /** 有效期（秒） */
    val expiresIn: Long = 0,
    val user: User,
)

/** 认证相关接口。实现可替换：远端 / 假数据 */
interface AuthRepository {
    suspend fun sendSmsCode(phone: String): AppResult<Unit>
    suspend fun login(phone: String, code: String): AppResult<Session>
    suspend fun profile(): AppResult<User>
}

/** 真实后端实现：接口统一返回 `{code, message, data}`，见 [ApiEnvelope] */
class RemoteAuthRepository(
    private val http: HttpClient,
    private val clock: AppClock,
) : AuthRepository {
    override suspend fun sendSmsCode(phone: String): AppResult<Unit> =
        http.post<ApiEnvelope<Unit>>(Api.SMS_CODE, jsonBody(SmsCodeRequest(phone))).unwrap().map { }

    override suspend fun login(phone: String, code: String): AppResult<Session> =
        http.post<ApiEnvelope<LoginResponse>>(Api.LOGIN, jsonBody(LoginRequest(phone, code))).unwrap().map {
            Session(
                token = it.token,
                refreshToken = it.refreshToken,
                expiresAtMillis = if (it.expiresIn > 0) clock.nowMillis() + it.expiresIn * 1000 else 0,
                user = it.user,
            )
        }

    override suspend fun profile(): AppResult<User> =
        http.get<ApiEnvelope<User>>(Api.PROFILE).unwrap()

    object Api {
        const val SMS_CODE = "/auth/sms-code"
        const val LOGIN = "/auth/login"
        const val PROFILE = "/user/profile"
    }
}
