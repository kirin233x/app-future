package com.carai.app.uikit.router

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.NativePages
import com.carai.app.core.router.RouteRequirement
import com.carai.app.uikit.page.Kit

/**
 * 路由门面（页面里直接用）。实际逻辑在 core 的 [AppRouter]：路由表、拦截器（登录校验等）、URL 解析；
 * 落地由 KuiklyNavigator → Kuikly RouterModule → 宿主 RouterAdapter。
 *
 * ```
 * Router.open(Pages.ORDER, mapOf("id" to 1))     // Kuikly 页
 * Router.open(NativePages.APP_SETTINGS)          // 原生页（宿主按 native/ 前缀分流）
 * Router.openUrl("carai://order?id=1")           // deeplink / push / H5 跳转
 * Router.back()
 * ```
 * 目标页取参：`params.optString("id")`
 */
object Router {
    val core: AppRouter get() = Kit.core.router

    fun open(page: String, params: Map<String, Any?> = emptyMap()): Boolean = core.open(page, params)
    fun openUrl(url: String): Boolean = core.openUrl(url)
    fun openNative(page: String, params: Map<String, Any?> = emptyMap()): Boolean =
        core.open(if (NativePages.isNative(page)) page else NativePages.PREFIX + page, params)
    fun back() = core.back()

    /** 按钮级前置条件：`if (!Router.ensure(LoginRequired)) return`，见 [AppRouter.ensure] */
    fun ensure(vararg required: RouteRequirement): Boolean = core.ensure(*required)
}
