package com.carai.app.domain.auth

import com.carai.app.core.log.Logger
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.core.net.SingleFlight
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.LoginBinding
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.SessionTokens
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * 令牌换新。多个请求同时发现过期时只换一次，其余等结果：refreshToken 通常只能用一次，重复提交会被服务端当成盗用而整体失效。
 */
class TokenRefresher(
    private val sessions: SessionManager,
    private val refresh: suspend (refreshToken: String) -> AppResult<SessionTokens>,
) {
    sealed interface Outcome {
        /** [session] 是同一次登录、令牌换新后的会话 */
        class Renewed(val session: Session) : Outcome
        /** 服务端拒绝，需要重新登录 */
        data object Rejected : Outcome
        /** 网络或服务器问题，登录态保留 */
        data object Unavailable : Outcome
        /** 期间登出或重新登录过，旧请求到此为止 */
        data object Ended : Outcome
    }

    private val log = Logger("TokenRefresher")
    private val flights = SingleFlight<Outcome>()

    suspend fun renew(stale: Session): Outcome = flights.run(stale.loginId.toString()) {
        // 发起的页面关闭也要做完：旧 refreshToken 已被服务端作废，结果丢了就只能重新登录
        withContext(NonCancellable) {
            val now = sessions.state.value
            when {
                now?.loginId != stale.loginId -> Outcome.Ended
                now.token != stale.token -> Outcome.Renewed(now)
                else -> when (val r = refresh(stale.refreshToken)) {
                    is AppResult.Success -> sessions.renew(stale, r.value)?.let(Outcome::Renewed) ?: Outcome.Ended
                    is AppResult.Failure -> {
                        log.w("refresh failed: ${r.error.message}")
                        if (r.error.isRejection()) Outcome.Rejected else Outcome.Unavailable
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
 * 一个请求从头到尾只用发起时那次登录的令牌：期间换了登录就不再重发，按 401 返回。
 * 放在 [SessionManager.sameLogin] 里的请求，取令牌时已经不是那次登录的，不发出去，也按 401 返回。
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
        val now = sessions.current
        val binding = currentCoroutineContext()[LoginBinding]
        if (binding != null && binding.loginId != now?.loginId) return HttpResponse(401, emptyMap(), ByteArray(0))
        var session = now ?: return chain.proceed(chain.request)
        if (session.needsRefresh(clock.nowMillis())) session = renew(session) ?: return chain.proceed(chain.request)

        val response = chain.proceed(chain.request.withToken(session.token))
        if (response.status != 401) return response

        if (refresher != null && session.canRefresh(clock.nowMillis())) {
            val next = renew(session) ?: return response
            // 令牌没变 = 暂时换不了，登录态保留
            if (next.token == session.token) return response
            val retried = chain.proceed(chain.request.withToken(next.token))
            if (retried.status != 401) return retried
            sessions.logoutIfStill(next, LogoutReason.UNAUTHORIZED)
            return retried
        }
        sessions.logoutIfStill(session, LogoutReason.UNAUTHORIZED)
        return response
    }

    /** 返回同一次登录换新后的会话；暂时换不了返回原会话；这次登录已经结束返回 null */
    private suspend fun renew(session: Session): Session? = when (val r = refresher?.renew(session)) {
        is TokenRefresher.Outcome.Renewed -> r.session.takeIf { sessions.loginId == it.loginId }
        TokenRefresher.Outcome.Rejected -> { sessions.logoutIfStill(session, LogoutReason.UNAUTHORIZED); null }
        TokenRefresher.Outcome.Ended -> null
        TokenRefresher.Outcome.Unavailable, null -> session
    }

    private fun HttpRequest.withToken(token: String) = newBuilder().header("Authorization", "Bearer $token").build()
}
