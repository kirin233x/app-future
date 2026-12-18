package com.carai.app.domain.auth

import com.carai.app.core.json.toJsonElement
import com.carai.app.core.router.RouteDecision
import com.carai.app.core.router.RouteInterceptor
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteRequest
import com.carai.app.domain.session.SessionManager

/**
 * 路由拦截：目标页 `RouteMeta.requireLogin = true` 且未登录时，改跳登录页，
 * 并带上 `redirect`（原页面名）和 `redirectParams`（原参数 JSON），登录成功后由登录页跳回。
 */
class LoginRequiredInterceptor(
    private val session: SessionManager,
    private val loginPage: String,
) : RouteInterceptor {
    override fun intercept(request: RouteRequest, meta: RouteMeta?): RouteDecision {
        if (meta?.requireLogin != true || session.isLoggedIn || request.page == loginPage) return RouteDecision.Proceed
        return RouteDecision.Redirect(
            RouteRequest(loginPage, mapOf("redirect" to request.page, "redirectParams" to request.params.toJsonElement().toString())),
        )
    }
}
