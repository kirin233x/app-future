package com.carai.app.core.router

import com.carai.app.core.log.Logger
import com.carai.app.core.net.Url
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 页面跳转的底层通道（SPI）。生产实现：uikit 的 KuiklyNavigator → Kuikly RouterModule → 各端宿主 RouterAdapter。
 * 页面名以 [NativePages.PREFIX] 开头的交给宿主打开原生页面。
 */
interface Navigator {
    /** [params] 里带 [RouteParams.REPLACE] 时，宿主用新页面替换当前页（登录 / 协议页完成后回到目标页） */
    fun open(page: String, params: Map<String, Any?>)
    fun back()
}

/** 路由保留参数名（业务参数不要重名） */
object RouteParams {
    /** "1" = 用新页面替换当前页面，三端宿主的 RouterAdapter 处理 */
    const val REPLACE = "_replace"
    /** 前置条件页完成后要继续打开的页面名 / 参数 JSON，见 [RouteResume] */
    const val REDIRECT = "redirect"
    const val REDIRECT_PARAMS = "redirectParams"
}

/** 路由元信息：在 App 启动时注册，供拦截器使用 */
data class RouteMeta(
    val page: String,
    val title: String = "",
    /** 前置条件（登录、协议、已绑车……），不满足时先去对应页面，满足后自动继续。见 [RouteRequirements] */
    val requires: Set<RouteRequirement> = emptySet(),
    /** 不受全局前置条件约束：用来「满足条件」的页面本身（如协议页），否则会互相重定向 */
    val skipGlobalRequirements: Boolean = false,
    val extras: Map<String, String> = emptyMap(),
)

data class RouteRequest(val page: String, val params: Map<String, Any?> = emptyMap())

sealed interface RouteDecision {
    data object Proceed : RouteDecision
    data class Redirect(val request: RouteRequest) : RouteDecision
    /** 拒绝跳转。[reason] 写日志；[userMessage] 不为空时由当前页面 toast 给用户 */
    data class Reject(val reason: String, val userMessage: String? = null) : RouteDecision
}

/** 一次被拒绝的跳转（[AppRouter.rejections]） */
data class RouteRejection(val request: RouteRequest, val reason: String, val userMessage: String?)

/**
 * 路由拦截器：灰度开关、功能下线降级到 H5、参数改写等「针对任意请求」的逻辑。
 * 「先登录 / 先同意协议 / 先绑车」这类条件不用写拦截器，在 [RouteMeta.requires] 里声明即可。
 *
 * [intercept] 是同步的：只读本地状态。需要网络或用户操作才能判断时，Redirect 到一个中间页，由它完成后继续。
 */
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
 * 一次跳转的流程：拦截器（按 order）→ 全局前置条件 → 页面前置条件（[RouteMeta.requires]）→ [Navigator]。
 * 拦截器在前：页面已下线时不会先让用户去登录。Redirect 后的新请求会重新走一遍（最多 5 次，防死循环）。
 */
class AppRouter(
    private val navigator: Navigator,
    /** 自定义 scheme，openUrl 识别 `scheme://page?query` */
    val scheme: String = "carai",
) {
    private val log = Logger("Router")
    private var metas: Map<String, RouteMeta> = emptyMap()
    private var interceptors: List<Pair<Int, RouteInterceptor>> = emptyList()

    /** 前置条件规则（登录 / 协议 / 绑车……），由业务层在启动时注册 */
    val requirements = RouteRequirements()

    private val _rejections = MutableSharedFlow<RouteRejection>(extraBufferCapacity = 8)
    /** 被拒绝的跳转；BasePage 订阅后对 userMessage 弹 toast */
    val rejections: SharedFlow<RouteRejection> = _rejections.asSharedFlow()

    fun register(vararg routes: RouteMeta) {
        metas = metas + routes.associateBy { it.page }
    }
    fun meta(page: String): RouteMeta? = metas[page]
    val routes: Collection<RouteMeta> get() = metas.values

    /** [order] 小的先执行，相同时按添加顺序 */
    fun addInterceptor(order: Int = 0, interceptor: RouteInterceptor) {
        interceptors = (interceptors + (order to interceptor)).sortedBy { it.first }
    }

    /**
     * 按钮级校验：点赞、控车、下单等「不跳页面但有前置条件」的操作，与页面用同一套规则。
     * 全部满足返回 true；否则打开第一个条件对应的页面并返回 false（用户完成后回到当前页，再次点击即可）。
     * ```
     * if (!Router.ensure(LoginRequired)) return
     * ```
     */
    fun ensure(vararg required: RouteRequirement): Boolean {
        when (val d = requirements.check(required.toList(), includeGlobal = true)) {
            RouteDecision.Proceed -> return true
            is RouteDecision.Redirect -> open(d.request.page, d.request.params)
            is RouteDecision.Reject -> reject(RouteRequest(""), d)
        }
        return false
    }

    /**
     * 前置条件页（登录 / 协议 / 绑车）完成后调用：有待继续的目标页时用它替换当前页，否则返回上一页。
     * 目标页会重新经过全部校验，所以多个条件会依次出现（先协议、再登录、再绑车）。
     * [param] 读取当前页面参数，如 `{ params.optString(it) }`。
     */
    fun finishAndResume(param: (String) -> String?) {
        val target = RouteResume.from(param)
        if (target == null || !open(target.page, target.params + (RouteParams.REPLACE to "1"))) back()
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
                    // 替换语义跟着走：登录页完成后目标页又要求绑车时，绑车页替换登录页
                    val replace = request.params[RouteParams.REPLACE]
                    request = if (replace == null) d.request else d.request.copy(params = d.request.params + (RouteParams.REPLACE to replace))
                }
                is RouteDecision.Reject -> {
                    reject(request, d)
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
        for ((_, i) in interceptors) {
            val d = i.intercept(request, meta)
            if (d != RouteDecision.Proceed) return d
        }
        val d = requirements.check(meta?.requires.orEmpty(), includeGlobal = meta?.skipGlobalRequirements != true)
        return if (d is RouteDecision.Redirect) RouteDecision.Redirect(RouteResume.attach(d.request, request)) else d
    }

    private fun reject(request: RouteRequest, d: RouteDecision.Reject) {
        log.w("reject ${request.page}: ${d.reason}")
        _rejections.tryEmit(RouteRejection(request, d.reason, d.userMessage))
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
