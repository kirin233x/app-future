package com.carai.app.domain.auth

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.json.jsonBody
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionTokens
import com.carai.app.domain.session.User
import com.carai.app.domain.verify.VerifyTicket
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
    /** refreshToken 有效期（秒） */
    val refreshExpiresIn: Long = 0,
)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class RefreshResponse(
    val token: String,
    /** 服务端轮换时返回新的；不轮换为空 */
    val refreshToken: String = "",
    val expiresIn: Long = 0,
    val refreshExpiresIn: Long = 0,
)

/** 认证相关接口。实现可替换：远端 / 假数据 */
interface AuthRepository {
    suspend fun sendSmsCode(phone: String): AppResult<Unit>
    suspend fun login(phone: String, code: String): AppResult<Session>
    suspend fun profile(): AppResult<User>
    /** 用 refreshToken 换新令牌 */
    suspend fun refresh(refreshToken: String): AppResult<SessionTokens>
    /** 注销当前账号，服务端核对 [ticket] */
    suspend fun deleteAccount(ticket: VerifyTicket): AppResult<Unit>
}

/** 真实后端实现：接口统一返回 `{code, message, data}`，见 [ApiEnvelope] */
class RemoteAuthRepository(
    private val http: HttpClient,
    private val clock: AppClock,
    /** 不带登录态拦截器的客户端：换令牌的请求不能再触发换令牌 */
    private val plainHttp: HttpClient = http,
) : AuthRepository {
    override suspend fun sendSmsCode(phone: String): AppResult<Unit> =
        http.post<ApiEnvelope<Boolean>>(Api.SMS_CODE, jsonBody(SmsCodeRequest(phone))).unwrap().map { }

    override suspend fun login(phone: String, code: String): AppResult<Session> =
        http.post<ApiEnvelope<LoginResponse>>(Api.LOGIN, jsonBody(LoginRequest(phone, code))).unwrap().map {
            Session(
                token = it.token,
                refreshToken = it.refreshToken,
                expiresAtMillis = expireAt(it.expiresIn),
                refreshExpiresAtMillis = expireAt(it.refreshExpiresIn),
                user = it.user,
            )
        }

    override suspend fun refresh(refreshToken: String): AppResult<SessionTokens> =
        plainHttp.post<ApiEnvelope<RefreshResponse>>(Api.REFRESH, jsonBody(RefreshRequest(refreshToken))).unwrap().map {
            SessionTokens(it.token, it.refreshToken, expireAt(it.expiresIn), expireAt(it.refreshExpiresIn))
        }

    private fun expireAt(seconds: Long): Long = if (seconds > 0) clock.nowMillis() + seconds * 1000 else 0

    override suspend fun profile(): AppResult<User> =
        http.get<ApiEnvelope<User>>(Api.PROFILE).unwrap()

    override suspend fun deleteAccount(ticket: VerifyTicket): AppResult<Unit> =
        http.post<ApiEnvelope<Boolean>>(Api.DELETE_ACCOUNT, headers = ticket.headers).unwrap().map { }

    object Api {
        const val SMS_CODE = "/auth/sms-code"
        const val LOGIN = "/auth/login"
        const val REFRESH = "/auth/refresh"
        const val PROFILE = "/user/profile"
        const val DELETE_ACCOUNT = "/user/deletion"
    }
}
