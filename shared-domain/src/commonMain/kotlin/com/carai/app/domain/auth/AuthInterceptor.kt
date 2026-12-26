package com.carai.app.domain.auth

import com.carai.app.core.log.Logger
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.SingleFlight
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionTokens
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 令牌换新。多个请求同时发现过期时只换一次，其余等结果：refreshToken 通常只能用一次，重复提交会被服务端当成盗用而整体失效。
 */
class TokenRefresher(
    private val sessions: SessionManager,
    private val refresh: suspend (refreshToken: String) -> AppResult<SessionTokens>,
) {
    enum class Outcome {
        RENEWED,
        /** 服务端拒绝，需要重新登录 */
        REJECTED,
        /** 网络或服务器问题，登录态保留 */
        UNAVAILABLE,
    }

    private val log = Logger("TokenRefresher")
    private val flights = SingleFlight<Outcome>()

    suspend fun renew(stale: Session): Outcome = flights.run(stale.user.id) {
        // 发起的页面关闭也要做完：旧 refreshToken 已被服务端作废，结果丢了就只能重新登录
        withContext(NonCancellable) {
            val now = sessions.state.value
            when {
                now == null -> Outcome.REJECTED
                now.token != stale.token -> Outcome.RENEWED
                else -> when (val r = refresh(stale.refreshToken)) {
                    is AppResult.Success -> if (sessions.renew(stale, r.value)) Outcome.RENEWED else Outcome.REJECTED
                    is AppResult.Failure -> {
                        log.w("refresh failed: ${r.error.message}")
                        if (r.error.isRejection()) Outcome.REJECTED else Outcome.UNAVAILABLE
                    }
                }
            }
        }
    }

    private fun AppError.isRejection() =
        this is AppError.Unauthorized || this is AppError.Business || (this is AppError.Http && status in 400..499 && status != 408 && status != 429)
}

/**
 * 给业务请求注入 `Authorization: Bearer <token>`。令牌快过期时先换新；服务端返回 401 时换新后重发一次，换不了才登出。
 *
 * @param accepts 哪些地址可以带令牌：用业务客户端下载 CDN 文件、请求第三方地址时，不能把登录令牌发给对方
 */
class AuthInterceptor(
    private val sessions: SessionManager,
    private val clock: AppClock,
    private val refresher: TokenRefresher? = null,
    private val accepts: (url: String) -> Boolean = { true },
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        if (chain.request.headers["Authorization"] != null || !accepts(chain.request.url)) return chain.proceed(chain.request)
        var session = sessions.current ?: return chain.proceed(chain.request)
        if (session.needsRefresh(clock.nowMillis())) session = renew(session) ?: return chain.proceed(chain.request)

        val response = chain.proceed(chain.request.withToken(session.token))
        if (response.status != 401) return response

        if (refresher != null && session.canRefresh(clock.nowMillis())) {
            val next = renew(session) ?: return response
            // 令牌没变 = 暂时换不了，登录态保留
            if (next.token == session.token) return response
            val retried = chain.proceed(chain.request.withToken(next.token))
            if (retried.status != 401) return retried
            logout(next)
            return retried
        }
        logout(session)
        return response
    }

    /** 返回换新后的会话；暂时换不了返回原会话；登录态已失效返回 null */
    private suspend fun renew(session: Session): Session? = when (refresher?.renew(session)) {
        TokenRefresher.Outcome.REJECTED -> { logout(session); null }
        TokenRefresher.Outcome.RENEWED -> sessions.current
        TokenRefresher.Outcome.UNAVAILABLE, null -> session
    }

    /** 期间可能已经换了账号重新登录，不能把新的登录态清掉 */
    private fun logout(session: Session) {
        if (sessions.state.value?.token == session.token) sessions.logout(LogoutReason.UNAUTHORIZED)
    }

    private fun HttpRequest.withToken(token: String) = newBuilder().header("Authorization", "Bearer $token").build()
}
