package com.carai.app.core.router

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.toJsonElement
import com.carai.app.core.json.toKotlin
import kotlinx.serialization.json.JsonObject

/**
 * 一个前置条件（标记接口）。core 只提供机制，具体有哪些条件由业务层定义，例如 domain 的
 * `LoginRequired`、`AgreementRequired(agreement)`、`VehicleRequired`。带参数的条件用 data class。
 */
interface RouteRequirement

/**
 * 前置条件规则表：每种条件登记一条规则，回答「满足了吗？没满足去哪个页面」。
 * ```
 * router.requirements.rule<LoginRequired> { if (session.isLoggedIn) null else RouteRequest(Pages.LOGIN) }
 * router.requirements.requireGlobally(AgreementRequired(Agreements.PRIVACY))
 * ```
 * 顺序：全局条件先于页面条件；同一组内按规则的登记顺序检查（而不是按 RouteMeta 里的书写顺序），
 * 保证全 App 的引导顺序一致。
 */
class RouteRequirements {
    @PublishedApi
    internal class Rule(val matches: (RouteRequirement) -> Boolean, val resolve: (RouteRequirement) -> RouteRequest?)

    @PublishedApi
    internal var rules: List<Rule> = emptyList()
    private var global: List<RouteRequirement> = emptyList()

    /** 登记条件 [R] 的规则：已满足返回 null，否则返回用来满足它的页面。同一类型重复登记时以先登记的为准 */
    inline fun <reified R : RouteRequirement> rule(noinline resolve: (R) -> RouteRequest?) {
        rules = rules + Rule({ it is R }, { resolve(it as R) })
    }

    /** 对所有页面生效的条件（RouteMeta.skipGlobalRequirements 的页面除外） */
    fun requireGlobally(vararg requirements: RouteRequirement) {
        global = global + requirements
    }

    /** 满足 → Proceed；不满足 → Redirect 到对应页面；没有登记规则 → Reject（宁可打不开，也不能漏校验） */
    internal fun check(required: Collection<RouteRequirement>, includeGlobal: Boolean): RouteDecision {
        for (group in listOf(if (includeGlobal) global else emptyList(), required)) {
            group.firstOrNull { r -> rules.none { it.matches(r) } }?.let {
                return RouteDecision.Reject("前置条件没有登记规则：$it", tr("页面暂不可用", "This page isn't available"))
            }
            for (rule in rules) {
                for (r in group) {
                    if (rules.first { it.matches(r) } !== rule) continue
                    rule.resolve(r)?.let { return RouteDecision.Redirect(it) }
                }
            }
        }
        return RouteDecision.Proceed
    }
}

/** 「先去 A 满足条件，再继续打开 B」：把 B 序列化在 A 的参数里（无状态，进程被杀重建后仍有效） */
object RouteResume {
    fun attach(via: RouteRequest, target: RouteRequest): RouteRequest = via.copy(
        params = via.params + buildMap {
            put(RouteParams.REDIRECT, target.page)
            put(RouteParams.REDIRECT_PARAMS, target.params.toJsonElement().toString())
            target.transition?.let { put(RouteParams.REDIRECT_TRANSITION, it.id) }
        },
    )

    /** 没有待继续的页面返回 null */
    fun from(param: (String) -> String?): RouteRequest? {
        val page = param(RouteParams.REDIRECT).orEmpty()
        if (page.isBlank()) return null
        val json = parseJsonOrNull(param(RouteParams.REDIRECT_PARAMS).orEmpty()) as? JsonObject
        return RouteRequest(page, json?.mapValues { (_, v) -> v.toKotlin() }.orEmpty(), RouteTransition.of(param(RouteParams.REDIRECT_TRANSITION)))
    }
}
