package com.carai.app.ui.base

import com.carai.app.domain.App
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.domain.AppGraph
import com.carai.app.domain.router.LoginRequired
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.runtime.AppRuntime
import com.carai.app.uikit.bridge.toDeviceInfo
import com.carai.app.uikit.page.BasePage
import com.carai.app.uikit.page.ErrorRecovery
import com.carai.app.uikit.router.Router
import kotlinx.coroutines.flow.first

/**
 * 业务页面基类：通过 [graph] 取 Repository / UseCase / 全局状态；底座能力用 `graph.core` 或 `Kit.core`。
 *
 * AppGraph 由宿主启动时的 [AppRuntime.start] 创建（Kuikly 页面与原生页面共用）；
 * 宿主没有接入 AppRuntime 时，第一个页面用 pageData 兜底创建。
 */
abstract class AppPage : BasePage() {
    protected val graph: AppGraph get() = App.graph

    override fun onSetup() {
        AppRuntime.ensureForKuikly(device = { pageData.toDeviceInfo() }, param = { params.optString(it) })
    }

    /** 登录失效：去登录，登录后页面自动重新加载。已经登录却仍被拒绝的不算，登录也解决不了 */
    override fun recoveryOf(error: AppError): ErrorRecovery? {
        val session = graph.sessionManager
        if (error !is AppError.Unauthorized || session.isLoggedIn) return null
        return ErrorRecovery(i18n("common_login_required"), i18n("common_go_login"), start = { Router.ensure(LoginRequired) }) { session.state.first { session.isLoggedIn } }
    }

    override fun onReady() {
        graph.onAppStart(AppRoutes.guardPages)
        // 系统重建了需要登录的页面，而登录已经失效：回到主页，不留在一个打不开的页面上
        val needsLogin = graph.core.router.meta(trackPageName)?.requires?.contains(LoginRequired) == true
        if (isRestored && needsLogin && graph.sessionManager.current == null) Router.toMain()
    }
}
