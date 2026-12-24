package com.carai.app.uikit.router

import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.router.RouteStack
import com.carai.app.core.router.RouteTransition
import com.carai.app.uikit.page.Kit

/**
 * 路由门面（页面里直接用），逻辑在 core 的 [AppRouter]。目标页用 `params.optString("id")` 取参。
 * ```
 * Router.push(Pages.ORDER, mapOf("id" to 1))     // 打开；原生页面同样用它（页面名 native/xxx）
 * Router.replace(Pages.PAY_RESULT)               // 替换当前页
 * Router.back()                                  // 关闭当前页
 * Router.backTo(2) / Router.backTo(Pages.ORDER)  // 退两级 / 退到指定页
 * Router.toMain("me")                            // 清掉上面的页面，主页切到「我的」
 *
 * val city = Router.pushForResult<String>(Pages.CITY) ?: return   // 等结果；用户直接返回时为 null
 * Router.back("beijing")                                          // 目标页交回结果
 * ```
 */
object Router {
    val core: AppRouter get() = Kit.core.router

    /** 当前页面栈（栈底在前） */
    val stack: RouteStack get() = core.stack
    val canGoBack: Boolean get() = stack.canGoBack

    /** [transition] 不传时用路由表里的。返回 false 表示被拦截器拒绝 */
    fun push(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): Boolean = core.push(page, params, transition)

    fun replace(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): Boolean = core.replace(page, params, transition)

    /** 结果类型不是 [T] 时也返回 null */
    suspend inline fun <reified T : Any> pushForResult(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): T? =
        core.pushForResult(page, params, transition) as? T

    fun back(result: Any? = null) = core.back(result)

    /** 退 [delta] 级；超过栈深时退到主页，不会退出 App */
    fun backTo(delta: Int) = core.backTo(delta)

    /** 退到栈里最近的 [page]，不在栈里返回 false */
    fun backTo(page: String): Boolean = core.backTo(page)

    fun toMain(tab: String? = null): Boolean = core.toMain(tab)

    /** 打开链接；不是本 App 的链接返回 false。扫码 / H5 / 推送得到的链接必须传对应 [source] */
    fun openUrl(url: String, source: LinkSource = LinkSource.APP): Boolean = core.openUrl(url, source)

    /**
     * 应用内打开网页；没有配置网页页面时返回 false。
     * @param scene 入口名，决定网页能用哪些方法（登记在 domain 的 `WebScenes`），见 docs/modules/web.md
     */
    fun openWeb(url: String, title: String = "", scene: String = ""): Boolean {
        val page = core.webPage ?: return false
        push(page, mapOf("url" to url, "title" to title, "scene" to scene))
        return true
    }

    /** 按钮级前置条件：`if (!Router.ensure(LoginRequired)) return`，见 [AppRouter.ensure] */
    fun ensure(vararg required: RouteRequirement): Boolean = core.ensure(*required)
}
