package com.carai.app.core.router

import com.carai.app.core.log.Logger
import com.carai.app.core.scan.ScanSchemes
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * 路由。页面里用 uikit 的 `Router` 门面，用法见 docs/modules/router.md。
 *
 * 一次跳转（push / replace / toMain 相同）：拦截器（按 order）→ 全局前置条件 → 页面前置条件（[RouteMeta.requires]）→ [Navigator]。
 * 拦截器在前：页面已下线时不会先让用户去登录。Redirect 后的新请求会重新走一遍（最多 5 次，防死循环）。
 *
 * 页面栈的真相在宿主。这里保存「宿主最近回报的栈 + 还没回报的指令」，[stack] 是两者推算的结果，
 * 所以连续调用（push 之后立刻 backTo）也能得到正确判断。Kuikly 线程与宿主主线程都会调用，状态全部用 CAS 更新。
 */
class AppRouter(
    private val navigator: Navigator,
    private val clock: AppClock = SystemClock,
    /** 自定义 scheme：`carai://page?k=v` */
    scheme: String = "carai",
    /** 主页页面名：栈底永远是它，打开它等于 [toMain] */
    val mainPage: String = "home",
) {
    private val log = Logger("Router")

    // 启动时在单线程登记，之后只读
    private var metas: Map<String, RouteMeta> = listOf(RouteMeta(NativePages.APP_SETTINGS), RouteMeta(NativePages.NATIVE_DEMO)).associateBy { it.page }
    private var interceptors: List<Pair<Int, RouteInterceptor>> = emptyList()

    /** 前置条件规则（登录 / 协议 / 绑车……），由业务层在启动时注册 */
    val requirements = RouteRequirements()

    val links = DeepLinks(scheme) { metas.values }

    /** 业务扫码规则只在 [LinkSource.SCAN] 生效，不扩大系统 Deep Link 的入口。 */
    val scanSchemes = ScanSchemes(scheme)

    /** 降级页：页面名没登记、Kuikly 里没有这个 @Page、外部链接无效时打开它（参数 `page` 是原页面名）。null = 不检查 */
    var notFoundPage: String? = null

    /** 应用内打开 https 网页的页面，收参数 `url`；null 时用系统浏览器 */
    var webPage: String? = null

    /** Kuikly 是否注册了该页面（ui 层提供）：路由表登记了但 @Page 名字写错时，不至于白屏 */
    var pageExists: (String) -> Boolean = { true }

    /** 外部链接打开时回调（埋点） */
    var onLinkOpened: (LinkOpened) -> Unit = {}

    private val _rejections = MutableSharedFlow<RouteRejection>(extraBufferCapacity = 8)
    /** 被拒绝的跳转；BasePage 订阅后对 userMessage 弹 toast */
    val rejections: SharedFlow<RouteRejection> = _rejections.asSharedFlow()

    private val _mainTab = MutableStateFlow<String?>(null)
    /** 主页待切换的 Tab；主页处理后调用 [consumeMainTab] */
    val mainTab: StateFlow<String?> = _mainTab.asStateFlow()
    fun consumeMainTab() { _mainTab.value = null }

    fun register(vararg routes: RouteMeta) {
        metas = metas + routes.associateBy { it.page }
    }
    fun meta(page: String): RouteMeta? = metas[page]
    val routes: Collection<RouteMeta> get() = metas.values

    /** [order] 小的先执行，相同时按添加顺序 */
    fun addInterceptor(order: Int = 0, interceptor: RouteInterceptor) {
        interceptors = (interceptors + (order to interceptor)).sortedBy { it.first }
    }

    // ---------------------------------------------------------------- 页面栈

    private data class Mirror(val seq: Int = 0, val host: RouteStack = RouteStack(), val pending: List<NavCommand> = emptyList()) {
        val stack: RouteStack = pending.fold(host) { s, c -> s.reduce(c) }
        /** 还开着、或者即将打开的页面 */
        fun isAlive(id: String) = id in host || pending.any { it.created()?.id == id }
    }

    private val mirror = MutableStateFlow(Mirror())

    val stack: RouteStack get() = mirror.value.stack
    val stackFlow: Flow<RouteStack> = mirror.map { it.stack }.distinctUntilChanged()

    /**
     * 宿主回报当前页面栈：启动后、每条指令执行后（[ack] = 指令的 seq）、用户手势 / 系统返回键关闭页面后。
     * [entries] 只需要 id 与页面名。
     */
    fun onHostStack(ack: Int, entries: List<RouteEntry>) {
        val now = mirror.updateAndGet { m ->
            val known = (m.host.entries + m.pending.mapNotNull { it.created() }).associateBy { it.id }
            m.copy(host = RouteStack(entries.map { known[it.id] ?: it }), pending = m.pending.filter { it.seq > ack })
        }
        waiting.value.keys.filterNot(now::isAlive).forEach(::settle)
        if (now.host.hasPage(mainPage)) pendingLink.getAndUpdate { null }?.let { (url, source) -> openLink(url, source, instant = true) }
    }

    private fun send(build: (seq: Int) -> NavCommand) {
        while (true) {
            val m = mirror.value
            val command = build(m.seq + 1)
            if (!mirror.compareAndSet(m, m.copy(seq = m.seq + 1, pending = m.pending + command))) continue
            log.i(command.describe())
            navigator.navigate(command)
            return
        }
    }

    private val idPrefix = Ids.uuid().take(8)
    private fun newId() = "$idPrefix-${idCounter.updateAndGet { it + 1 }}"
    private val idCounter = MutableStateFlow(0)

    // ---------------------------------------------------------------- 打开

    /** 打开新页面。返回 false 表示被拦截器拒绝；重复点击被忽略时仍返回 true（目标页正在打开） */
    fun push(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): Boolean =
        go(RouteRequest(page, params, transition), replace = false)

    /** 用新页面替换当前页（当前页关闭）。当前是主页时等于 [push]，保证栈底始终是主页 */
    fun replace(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): Boolean =
        go(RouteRequest(page, params, transition), replace = true)

    /**
     * 打开页面并等它返回结果（[back] 的参数）。用户手势返回、被 toMain 清掉、跳转被拒绝都返回 null。
     * 中途经过登录 / 协议页或被 [replace] 时，结果由最后替换上来的页面给出。
     */
    suspend fun pushForResult(page: String, params: Map<String, Any?> = emptyMap(), transition: RouteTransition? = null): Any? {
        val waiter = CompletableDeferred<Any?>()
        go(RouteRequest(page, params, transition), replace = false, waiter = waiter)
        try {
            return waiter.await()
        } finally {
            // 发起方页面已销毁（协程取消）：不再等
            waiting.update { w -> w.filterValues { it !== waiter } }
        }
    }

    /** 清掉主页之上的所有页面；[tab] 不为空时主页切到该 Tab。主页不在栈里时新建 */
    fun toMain(tab: String? = null): Boolean =
        go(RouteRequest(mainPage, if (tab == null) emptyMap() else mapOf(PARAM_TAB to tab)), replace = false)

    private fun go(initial: RouteRequest, replace: Boolean, instant: Boolean = false, waiter: CompletableDeferred<Any?>? = null): Boolean {
        var request = initial
        repeat(MAX_REDIRECTS) {
            when (val d = decide(request)) {
                RouteDecision.Proceed -> {
                    commit(request, replace, instant, waiter)
                    return true
                }
                is RouteDecision.Redirect -> {
                    log.i("redirect ${request.page} → ${d.request.page}")
                    request = d.request
                }
                is RouteDecision.Reject -> {
                    reject(request, d)
                    waiter?.complete(null)
                    return false
                }
            }
        }
        log.e("too many redirects: ${initial.page}")
        waiter?.complete(null)
        return false
    }

    private fun decide(request: RouteRequest): RouteDecision {
        val meta = metas[request.page]
        for ((_, i) in interceptors) {
            val d = i.intercept(request, meta)
            if (d != RouteDecision.Proceed) return d
        }
        val d = requirements.check(meta?.requires.orEmpty(), includeGlobal = meta?.skipGlobalRequirements != true)
        return if (d is RouteDecision.Redirect) RouteDecision.Redirect(RouteResume.attach(d.request, request)) else d
    }

    private fun commit(checked: RouteRequest, replace: Boolean, instant: Boolean, waiter: CompletableDeferred<Any?>?) {
        if (checked.page == mainPage) {
            waiter?.complete(null)
            showMain(checked.params[PARAM_TAB]?.toString())
            return
        }
        val request = orNotFound(checked)
        val meta = metas[request.page]
        val top = stack.top
        val now = clock.nowMillis()
        val duplicated = top != null && top.isSameTarget(request.page, request.params) &&
            (meta?.launchMode == LaunchMode.SINGLE_TOP || now - lastOpenAt < REPEAT_WINDOW_MS)
        if (duplicated) {
            log.i("ignore duplicate ${request.page}")
            waiter?.complete(null)
            return
        }
        lastOpenAt = now
        val entry = RouteEntry(newId(), request.page, request.params + openParams(request.page))
        val transition = if (instant) RouteTransition.NONE else request.transition ?: meta?.transition ?: RouteTransition.SLIDE
        if (waiter != null) waiting.update { it + (entry.id to waiter) }
        if (replace && top?.page != mainPage) {
            // 发起方等的是「这一步」的结果，由替换上来的页面接着给
            if (top != null) waiting.update { w -> w[top.id]?.let { w - top.id + (entry.id to it) } ?: w }
            send { NavCommand.Replace(it, entry, transition) }
        } else {
            send { NavCommand.Push(it, entry, transition) }
        }
    }

    /** 真正打开一个页面时附加的内部参数（追踪 id），名字以 `_` 开头 */
    var openParams: (page: String) -> Map<String, Any?> = { emptyMap() }

    private var lastOpenAt = Long.MIN_VALUE / 2
    private var lastBackAt = Long.MIN_VALUE / 2

    private fun showMain(tab: String?) {
        if (tab != null) _mainTab.value = tab
        if (stack.top?.page != mainPage) send { NavCommand.Main(it, RouteEntry(newId(), mainPage)) }
    }

    private fun orNotFound(request: RouteRequest): RouteRequest {
        val fallback = notFoundPage ?: return request
        val page = request.page
        val reason = when {
            page !in metas -> "页面未在路由表登记"
            !NativePages.isNative(page) && !pageExists(page) -> "没有对应的 @Page"
            else -> return request
        }
        log.e("$reason：$page")
        return RouteRequest(fallback, mapOf("page" to page, "reason" to reason), request.transition)
    }

    private fun reject(request: RouteRequest, d: RouteDecision.Reject) {
        log.w("reject ${request.page}: ${d.reason}")
        _rejections.tryEmit(RouteRejection(request, d.reason, d.userMessage))
    }

    // ---------------------------------------------------------------- 返回

    /** 关闭当前页，[result] 交给 [pushForResult] 的发起方。连点两次只退一页；要退多页用 [backTo] */
    fun back(result: Any? = null) {
        val now = clock.nowMillis()
        if (now - lastBackAt < REPEAT_WINDOW_MS) return
        lastBackAt = now
        val top = stack.top
        if (result != null && top != null && top.id in waiting.value) results.update { it + (top.id to result) }
        backTo(1)
    }

    /** 退 [delta] 级；超过栈深时退到主页，不会退出 App；[delta] <= 0 无操作 */
    fun backTo(delta: Int) {
        if (delta <= 0) return
        val s = stack
        if (s.size in 1..delta) showMain(null) else send { NavCommand.Back(it, delta, s.top?.id) }
    }

    /** 退到栈里最近的 [page]；不存在返回 false（不跳转） */
    fun backTo(page: String): Boolean {
        val s = stack
        val target = s.nearest(page) ?: return false
        if (target != s.top) send { NavCommand.BackTo(it, target.id) }
        return true
    }

    private val waiting = MutableStateFlow<Map<String, CompletableDeferred<Any?>>>(emptyMap())
    private val results = MutableStateFlow<Map<String, Any>>(emptyMap())

    /** 页面确实关闭后才交付结果，发起方拿到时自己已经回到栈顶 */
    private fun settle(id: String) {
        val waiter = waiting.getAndUpdate { it - id }[id] ?: return
        val result = results.getAndUpdate { it - id }[id]
        lastBackAt = Long.MIN_VALUE / 2 // 发起方可能紧接着 back()，不是连点
        waiter.complete(result)
    }

    // ---------------------------------------------------------------- 前置条件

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
            is RouteDecision.Redirect -> go(d.request, replace = false)
            is RouteDecision.Reject -> reject(RouteRequest(""), d)
        }
        return false
    }

    /** 只判断是否满足，不打开任何页面。用于「能不能在后台查一下」这类没有用户操作的场景 */
    fun meets(required: Collection<RouteRequirement>): Boolean =
        requirements.check(required, includeGlobal = true) == RouteDecision.Proceed

    /**
     * 前置条件页（登录 / 协议 / 绑车）完成后调用：有待继续的目标页时用它替换当前页，否则返回上一页（结果为 true）。
     * 目标页会重新经过全部校验，所以多个条件会依次出现（先协议、再登录、再绑车）。
     * [param] 读取当前页面参数，如 `{ params.optString(it) }`。
     */
    fun finishAndResume(param: (String) -> String?) {
        val target = RouteResume.from(param)
        if (target == null || !go(target, replace = true)) back(true)
    }

    // ---------------------------------------------------------------- 链接

    private val pendingLink = MutableStateFlow<Pair<String, LinkSource>?>(null)

    /**
     * 打开链接（规则见 [DeepLinks]）。返回 false 表示不是本 App 能处理的链接，调用方可以交给浏览器。
     * 外部来源只能打开 [RouteMeta.exported] 的页面；冷启动时主页还没出来，先记下，等主页入栈后再打开，这样返回能回到主页。
     */
    fun openUrl(url: String, source: LinkSource = LinkSource.APP): Boolean {
        // 冷启动也只分发一次，等主页入栈后再按原来源校验目标页。
        val link = if (source == LinkSource.SCAN) {
            scanSchemes.resolve(url) ?: return false
        } else url
        if (source.isExternal && !stack.hasPage(mainPage)) {
            if (links.resolve(link) == LinkTarget.NotOurs) return false
            pendingLink.value = link to source
            return true
        }
        return openLink(link, source, instant = false)
    }

    /** [instant]：冷启动时不要转场，否则会先看到主页闪一下 */
    private fun openLink(url: String, source: LinkSource, instant: Boolean): Boolean {
        val target = links.resolve(url)
        if (target == LinkTarget.NotOurs) return false
        if (target == LinkTarget.Wake) return true
        val request = (target as? LinkTarget.Page)?.request?.takeIf { !source.isExternal || metas[it.page]?.exported == true }
        if (source.isExternal) onLinkOpened(LinkOpened(source, request?.page))
        if (request == null) {
            // 内部下发的 https 链接没有对应页面：是普通网页，用浏览器打开
            if (!source.isExternal && url.startsWith("https", ignoreCase = true)) return false
            // 业务码可能把敏感内容带进路径，扫码失败时只记录来源。
            val detail = if (source == LinkSource.SCAN) source.id else "${url.substringBefore('?')} (${source.id})"
            log.w("no page for link: $detail")
            val fallback = notFoundPage ?: return false
            return go(RouteRequest(fallback, mapOf("reason" to "链接没有对应页面或不允许外部打开")), replace = false, instant = instant)
        }
        val tagged = if (source.isExternal) request.params + (RouteParams.SOURCE to source.id) else request.params
        return go(RouteRequest(request.page, tagged), replace = false, instant = instant)
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val REPEAT_WINDOW_MS = 400L
        const val PARAM_TAB = "tab"
    }
}

/** 指令会新建的页面 */
private fun NavCommand.created(): RouteEntry? = when (this) {
    is NavCommand.Push -> entry
    is NavCommand.Replace -> entry
    is NavCommand.Main -> entry
    else -> null
}

/** 日志只写参数名，不写参数值 */
private fun NavCommand.describe(): String = when (this) {
    is NavCommand.Push -> "push ${entry.page} ${entry.params.keys}"
    is NavCommand.Replace -> "replace → ${entry.page} ${entry.params.keys}"
    is NavCommand.Back -> "back $delta"
    is NavCommand.BackTo -> "backTo $target"
    is NavCommand.Main -> "toMain"
}
