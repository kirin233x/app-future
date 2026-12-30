package com.carai.app.domain.web

import com.carai.app.core.i18n.i18n
import com.carai.app.core.web.WebApi
import com.carai.app.core.web.WebOpenDecision
import com.carai.app.core.web.WebPolicy
import com.carai.app.core.web.WebScene
import com.carai.app.core.web.WebScopes
import com.carai.app.core.web.WebSite

/**
 * 网站规则：不同域名不同待遇，从上到下取第一条匹配的。
 * 可以用远程配置 `web_sites` 整表替换，临时封禁或放开一个域名不用发版。
 */
object WebSites {
    val default = listOf(
        // 占位域名，接入时替换；和 AppEnvironments 的接口域名一起改
        WebSite("CarAI", listOf("h5.example.com", "app.example.com"), WebScopes.ALL, showHost = false, query = mapOf("from" to "app")),
        WebSite("合作商户", listOf("partner.example.com"), setOf(WebScopes.BASIC, WebScopes.DEVICE)),
        WebSite("其他网站"),
    )
}

/** 打开网页的入口。用法：`Router.openWeb(url, scene = WebScenes.ACTIVITY.id)` */
object WebScenes {
    /** 活动、Banner：可以分享 */
    val ACTIVITY = WebScene("activity", share = true)
    /** 协议、帮助文档：只看内容 */
    val DOCUMENT = WebScene("document", scopes = setOf(WebScopes.BASIC))
    /** 推送、消息中心：地址来自服务端，但可能是商家填的 */
    val MESSAGE = WebScene("message", confirmExternal = true)
    /** 扫码：任何人都能贴一张码，不给登录态和车辆信息 */
    val SCAN = WebScene("scan", scopes = setOf(WebScopes.BASIC, WebScopes.DEVICE), confirmExternal = true)
    /** 帖子、聊天里别人发的链接 */
    val USER_CONTENT = WebScene("user_content", scopes = setOf(WebScopes.BASIC), confirmExternal = true)

    /** 购车：选配、整车订单和合同。地址由服务端下发 */
    val CAR_SALE = WebScene("car_sale", share = true)

    val all = arrayOf(ACTIVITY, DOCUMENT, MESSAGE, SCAN, USER_CONTENT, CAR_SALE)
}

/** 组装 App 的网页能力。[modules] 由各业务提供 */
fun createWebApi(sites: () -> List<WebSite>, vararg modules: com.carai.app.core.web.WebModule): WebApi =
    WebApi(WebPolicy { sites().ifEmpty { WebSites.default } }).apply {
        registerScenes(*WebScenes.all)
        // 明文地址先升级，能不能打开由服务器决定；不支持 https 的网站会显示加载失败
        addOpenInterceptor { url, _, _ ->
            when {
                url.startsWith("http://", ignoreCase = true) -> WebOpenDecision.Rewrite("https://" + url.substring(7))
                !url.startsWith("https://", ignoreCase = true) -> WebOpenDecision.Block(i18n("web_unsupported_link"))
                else -> WebOpenDecision.Proceed
            }
        }
        addOpenInterceptor { url, site, _ -> if (site.query.isEmpty()) WebOpenDecision.Proceed else WebOpenDecision.Rewrite(appendQuery(url, site.query)) }
        register(*modules)
    }

/** 追加参数，已有同名参数时不覆盖；保留 `#` 后面的部分 */
internal fun appendQuery(url: String, params: Map<String, String>): String {
    val hash = url.indexOf('#').let { if (it < 0) "" else url.substring(it) }
    val base = url.removeSuffix(hash)
    val existing = base.substringAfter('?', "").split('&').map { it.substringBefore('=') }.toSet()
    val extra = params.filterKeys { it !in existing }.entries.joinToString("&") { "${it.key}=${it.value}" }
    if (extra.isEmpty()) return url
    val joiner = when {
        '?' !in base -> "?"
        base.endsWith("?") || base.endsWith("&") -> ""
        else -> "&"
    }
    return base + joiner + extra + hash
}
