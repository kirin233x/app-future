package com.carai.app.domain.router

import com.carai.app.domain.contract.CarApi
import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.RouteRequirement
import com.carai.app.domain.agreement.Agreement
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.SessionManager

/** 需要登录 */
data object LoginRequired : RouteRequirement

/** 需要同意某份协议；按账号记录的协议隐含「需要登录」 */
data class AgreementRequired(val agreement: Agreement) : RouteRequirement

/** 需要已绑定车辆（隐含「需要登录」）。车辆列表还没加载完时放行，由目标页自己处理 */
data object VehicleRequired : RouteRequirement

/** 用来满足前置条件的页面名，由 ui 层传入（domain 不认识具体页面） */
data class GuardPages(val login: String, val agreement: String, val bindVehicle: String)

/**
 * 全 App 的路由前置条件规则，引导顺序就是这里的登记顺序。
 * 新增一种条件（实名认证、车主认证、会员……）：上面加一个 RouteRequirement + 这里加一条 rule，
 * 之后页面 `RouteMeta.requires`、按钮 `Router.ensure(...)`、deeplink、原生页面全部生效。
 */
internal fun AppRouter.installAppRules(
    pages: GuardPages,
    session: SessionManager,
    agreements: AgreementManager,
    /** 用到时才取：登记规则不该把爱车模块创建出来 */
    car: () -> CarApi,
) {
    val login = RouteRequest(pages.login)
    requirements.rule<LoginRequired> { if (session.isLoggedIn) null else login }
    requirements.rule<AgreementRequired> { r ->
        when {
            r.agreement.perUser && !session.isLoggedIn -> login
            agreements.isAccepted(r.agreement) -> null
            else -> RouteRequest(pages.agreement, mapOf("id" to r.agreement.id))
        }
    }
    requirements.rule<VehicleRequired> {
        val garage = car().garageNow
        when {
            !session.isLoggedIn -> login
            garage.loaded && garage.cars.isEmpty() -> RouteRequest(pages.bindVehicle)
            else -> null
        }
    }
    requirements.requireGlobally(AgreementRequired(Agreements.PRIVACY))
}
