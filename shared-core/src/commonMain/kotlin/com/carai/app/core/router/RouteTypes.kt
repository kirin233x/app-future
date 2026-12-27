package com.carai.app.core.router

/** 路由保留参数名：业务参数不要用 `_` 开头，也不要与下面重名；外部链接里带的会被丢弃 */
object RouteParams {
    /** 前置条件页完成后要继续打开的页面名 / 参数 JSON / 转场，见 [RouteResume] */
    const val REDIRECT = "redirect"
    const val REDIRECT_PARAMS = "redirectParams"
    const val REDIRECT_TRANSITION = "redirectTransition"
    /** 页面由哪种外部来源打开（[LinkSource.id]），BasePage 会带进 page_view 埋点 */
    const val SOURCE = "_source"
    /** 打开这个页面的那次操作（`core.tracer`） */
    const val TRACE = "_trace"
    /** 页面不是用户打开的，是系统重建的（只有 Android 会） */
    const val RESTORED = "_restored"

    fun isReserved(name: String) =
        name.startsWith("_") || name == REDIRECT || name == REDIRECT_PARAMS || name == REDIRECT_TRANSITION
}

/** 转场动画，返回时用对应的反向动画。三端宿主按 [id] 落地 */
enum class RouteTransition(val id: String) {
    /** 从右侧滑入（默认） */
    SLIDE("slide"),
    /** 从底部弹出：登录、协议、选择器等「临时插入」的页面 */
    BOTTOM("bottom"),
    FADE("fade"),
    NONE("none");

    companion object {
        fun of(id: String?): RouteTransition? = entries.firstOrNull { it.id == id }
    }
}

enum class LaunchMode {
    /** 每次都新开一页 */
    STANDARD,
    /** 栈顶已经是同一页面且参数相同时不重复打开 */
    SINGLE_TOP,
}

/** 路由元信息：App 启动时登记，一个页面一条 */
data class RouteMeta(
    val page: String,
    val title: String = "",
    /** 前置条件（登录、协议、已绑车……），不满足时先去对应页面，满足后自动继续。见 [RouteRequirements] */
    val requires: Set<RouteRequirement> = emptySet(),
    /** 不受全局前置条件约束：用来「满足条件」的页面本身（如协议页），否则会互相重定向 */
    val skipGlobalRequirements: Boolean = false,
    /** 允许外部链接（浏览器、推送、扫码）直接打开。默认不允许，工具箱 / 调试等内部页不要打开 */
    val exported: Boolean = false,
    /** https 链接的 path 规则，如 `/post/:id`（`:id` 成为页面参数）。见 [DeepLinks] */
    val links: List<String> = emptyList(),
    val transition: RouteTransition = RouteTransition.SLIDE,
    val launchMode: LaunchMode = LaunchMode.STANDARD,
    val extras: Map<String, String> = emptyMap(),
)

/** [transition] 为 null 时用 [RouteMeta.transition] */
data class RouteRequest(
    val page: String,
    val params: Map<String, Any?> = emptyMap(),
    val transition: RouteTransition? = null,
)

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

/** 宿主内置的原生页面（各端按 native/ 前缀分流） */
object NativePages {
    const val PREFIX = "native/"
    /** 本 App 的系统设置页：在系统设置里打开，不进入页面栈 */
    const val APP_SETTINGS = "native/app_settings"
    /** 原生示例页（演示 Kuikly → 原生跳转，宿主可替换为自己的原生页） */
    const val NATIVE_DEMO = "native/demo"

    fun isNative(page: String) = page.startsWith(PREFIX)
}
