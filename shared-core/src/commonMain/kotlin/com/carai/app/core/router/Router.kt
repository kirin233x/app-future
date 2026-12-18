package com.carai.app.core.router

import com.carai.app.core.log.Logger
import com.carai.app.core.net.Url

/**
 * 页面跳转的底层通道（SPI）。生产实现：uikit 的 KuiklyNavigator → Kuikly RouterModule → 各端宿主 RouterAdapter。
 * 页面名以 [NativePages.PREFIX] 开头的交给宿主打开原生页面。
 */
interface Navigator {
    fun open(page: String, params: Map<String, Any?>)
    fun back()
}

/** 路由元信息：在 App 启动时注册，供拦截器使用 */
data class RouteMeta(
    val page: String,
    val title: String = "",
    /** 需要登录：未登录时被 LoginInterceptor 重定向到登录页 */
    val requireLogin: Boolean = false,
    val extras: Map<String, String> = emptyMap(),
)

data class RouteRequest(val page: String, val params: Map<String, Any?> = emptyMap())

sealed interface RouteDecision {
    data object Proceed : RouteDecision
    data class Redirect(val request: RouteRequest) : RouteDecision
    data class Reject(val reason: String) : RouteDecision
}

/** 路由拦截器：登录校验、灰度开关、页面降级等 */
fun interface RouteInterceptor {
    fun intercept(request: RouteRequest, meta: RouteMeta?): RouteDecision
}

/** 宿主内置的原生页面（各端 RouterAdapter 识别 native/ 前缀） */
object NativePages {
    const val PREFIX = "native/"
    /** 本 App 的系统设置页 */
    const val APP_SETTINGS = "native/app_settings"
    /** 原生示例页（演示 Kuikly → 原生跳转，宿主可替换为自己的原生页） */
    const val NATIVE_DEMO = "native/demo"

    fun isNative(page: String) = page.startsWith(PREFIX)
}

/**
 * 路由门面。
 * ```
 * router.open(Pages.ORDER_DETAIL, mapOf("id" to 123))
 * router.openUrl("carai://order_detail?id=123")      // 推送 / 外链 / 服务端下发
 * router.open(NativePages.APP_SETTINGS)
 * router.back()
 * ```
 * 拦截器按添加顺序执行，Redirect 后的新请求会再次经过所有拦截器（最多 5 次，防死循环）。
 */
class AppRouter(
    private val navigator: Navigator,
    /** 自定义 scheme，openUrl 识别 `scheme://page?query` */
    val scheme: String = "carai",
) {
    private val log = Logger("Router")
    private var metas: Map<String, RouteMeta> = emptyMap()
    private var interceptors: List<RouteInterceptor> = emptyList()

    fun register(vararg routes: RouteMeta) {
        metas = metas + routes.associateBy { it.page }
    }
    fun meta(page: String): RouteMeta? = metas[page]
    val routes: Collection<RouteMeta> get() = metas.values

    fun addInterceptor(interceptor: RouteInterceptor) {
        interceptors = interceptors + interceptor
    }

    /** 返回是否真正发起了跳转（被拦截器拒绝时为 false） */
    fun open(page: String, params: Map<String, Any?> = emptyMap()): Boolean {
        var request = RouteRequest(page, params)
        repeat(MAX_REDIRECTS) {
            when (val d = decide(request)) {
                RouteDecision.Proceed -> {
                    log.i("open ${request.page} ${request.params.keys}")
                    navigator.open(request.page, request.params)
                    return true
                }
                is RouteDecision.Redirect -> {
                    log.i("redirect ${request.page} → ${d.request.page}")
                    request = d.request
                }
                is RouteDecision.Reject -> {
                    log.w("reject ${request.page}: ${d.reason}")
                    return false
                }
            }
        }
        log.e("too many redirects: $page")
        return false
    }

    /** 打开 `carai://page?k=v`；scheme 不匹配返回 false */
    fun openUrl(url: String): Boolean {
        val req = parseUrl(url) ?: return false
        return open(req.page, req.params)
    }

    fun parseUrl(url: String): RouteRequest? {
        val prefix = "$scheme://"
        if (!url.startsWith(prefix)) return null
        val rest = url.removePrefix(prefix)
        val page = rest.substringBefore('?').trimEnd('/')
        if (page.isEmpty()) return null
        val query = rest.substringAfter('?', "")
        val params = query.split('&').filter { it.contains('=') }.associate {
            Url.decode(it.substringBefore('=')) to Url.decode(it.substringAfter('='))
        }
        return RouteRequest(page, params)
    }

    fun back() = navigator.back()

    private fun decide(request: RouteRequest): RouteDecision {
        val meta = metas[request.page]
        for (i in interceptors) {
            val d = i.intercept(request, meta)
            if (d != RouteDecision.Proceed) return d
        }
        return RouteDecision.Proceed
    }

    private companion object {
        const val MAX_REDIRECTS = 5
    }
}

/** 单测用：记录跳转 */
class RecordingNavigator : Navigator {
    val opened = mutableListOf<RouteRequest>()
    var backCount = 0
        private set
    override fun open(page: String, params: Map<String, Any?>) { opened += RouteRequest(page, params) }
    override fun back() { backCount++ }
}
