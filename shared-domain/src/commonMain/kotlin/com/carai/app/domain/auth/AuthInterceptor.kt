package com.carai.app.domain.auth

import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.domain.session.LogoutReason
import com.carai.app.domain.session.SessionManager

/** 给业务请求注入 `Authorization: Bearer <token>`；服务端返回 401 时清理登录态 */
class AuthInterceptor(private val sessions: SessionManager) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val token = sessions.token
        val request = if (token != null && chain.request.headers["Authorization"] == null) {
            chain.request.newBuilder().header("Authorization", "Bearer $token").build()
        } else {
            chain.request
        }
        val response = chain.proceed(request)
        if (response.status == 401 && token != null) sessions.logout(LogoutReason.UNAUTHORIZED)
        return response
    }
}
