package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.util.WebUrlRules
import com.carai.app.core.web.WebApi
import com.carai.app.core.web.WebBridge
import com.carai.app.core.web.WebOpenDecision
import com.carai.app.core.web.WebPageHost
import com.carai.app.core.web.WebSite
import com.carai.app.uikit.components.ErrorView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 网页容器的状态：[web] 控制加载与前进后退，[site] 是当前网页适用的规则 */
class WebContainerState internal constructor(val web: WebViewState) {
    var site by mutableStateOf<WebSite?>(null)
        internal set
    /** 网页用 `page.setTitle` 设置的标题，空 = 没设置 */
    var customTitle by mutableStateOf("")
        internal set
    /** 网页用 `page.confirmLeave` 声明的离开提示，空 = 直接离开 */
    internal var leaveHint by mutableStateOf("")
    /** 不能打开的原因，null = 正常 */
    var blocked by mutableStateOf<String?>(null)
        internal set

    /**
     * 离开网页（返回上一页、关闭）前调用：网页说有没提交的内容时先问用户，返回 false = 留下。
     * 选「离开」一定能走，网页只能多问一句，不能把人困住。
     */
    suspend fun confirmLeave(overlay: OverlayController): Boolean {
        val hint = leaveHint
        if (hint.isEmpty() || blocked != null || web.error != null) return true
        val s = UiStrings.now
        return overlay.confirm(s.leavePage, hint, s.leave, s.stay, destructive = true).also { if (it) leaveHint = "" }
    }

    val title: String get() = customTitle.ifEmpty { web.title }
    /** 当前网页的域名，用来提醒用户在哪个网站；自家网站返回 null */
    val hostHint: String? get() = if (site?.showHost == true) WebUrlRules.hostOf(web.url)?.takeIf { it.isNotEmpty() } else null
}

@Composable
fun rememberWebContainerState(): WebContainerState {
    val web = rememberWebViewState()
    return remember(web) { WebContainerState(web) }
}

/**
 * 带能力的网页：在 [AppWebView] 之上按域名规则开放 JS 方法，自带进度条、错误页、离开 App 前的确认。
 * 网页能做什么由 [api] 里登记的方法、域名规则和入口 [scene] 决定，这里不用传回调。
 * ```
 * WebContainer(graph.web, url, Modifier.fillMaxSize(), scene = WebScenes.ACTIVITY.id, onClose = { Router.back(it) })
 * // 嵌在页面里、需要页面自己的方法时：
 * WebContainer(remember { graph.web.extend(OrderWebModule(viewModel)) }, url, Modifier.height(400.dp))
 * ```
 * 只是显示一段富文本、不需要 JS 方法时直接用 [AppWebView]。
 *
 * @param html 显示 App 自带的 HTML，权限由 [htmlSite] 决定
 * @param isActive 页面不在前台时返回 false，此时网页不能弹提示、不能关闭页面
 * @param onClose 网页要求关闭，参数是网页给的结果；默认不处理
 */
@Composable
fun WebContainer(
    api: WebApi,
    url: String,
    modifier: Modifier = Modifier,
    state: WebContainerState = rememberWebContainerState(),
    scene: String = "",
    html: String? = null,
    htmlSite: WebSite? = null,
    isActive: () -> Boolean = { true },
    onClose: (result: Any?) -> Unit = {},
) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("web")
    val active by rememberUpdatedState(isActive)
    val close by rememberUpdatedState(onClose)
    val webScene = remember(api, scene) { api.sceneOf(scene) }
    var target by remember(url, html) { mutableStateOf<String?>(null) }

    val bridge = remember(api, webScene, state) {
        val page = object : WebPageHost {
            override fun toast(text: String) { if (active()) overlay.toast(text) }
            override suspend fun confirm(title: String, message: String): Boolean = active() && overlay.confirm(title, message)
            // 被别的页面盖住后网页脚本仍可能在跑，此时关闭会关错页面
            override fun close(result: Any?) { if (active()) close.invoke(result) }
            override fun setTitle(title: String) { state.customTitle = title }
            override fun reload() = state.web.reload()
            override fun setLeaveHint(message: String) { state.leaveHint = message }
        }
        WebBridge(api, webScene, page, scope, Kit.core.clock, htmlSite) { state.web.evaluate(it) }
    }
    DisposableEffect(bridge) { onDispose { bridge.dispose() } }

    // 开始加载新的网页，前一个网页的表单已经不在了
    LaunchedEffect(state.web.loading) { if (state.web.loading) state.leaveHint = "" }

    LaunchedEffect(url, html, webScene) {
        state.blocked = null
        if (html != null) { target = ""; return@LaunchedEffect }
        when (val d = api.prepare(url, webScene)) {
            is WebOpenDecision.Block -> state.blocked = d.message
            is WebOpenDecision.Rewrite -> {
                val site = api.policy.siteOf(d.url)
                val host = WebUrlRules.hostOf(d.url).orEmpty()
                if (webScene.confirmExternal && site.hosts.isEmpty() && !overlay.confirm(UiStrings.now.openWebsite, UiStrings.now.openWebsiteHint(host), UiStrings.now.open)) {
                    close(null)
                    return@LaunchedEffect
                }
                state.site = site
                target = d.url
            }
            WebOpenDecision.Proceed -> target = url
        }
    }
    // 开始加载、收到标题、加载完成、单页应用跳转时都重新注入；重复注入没有副作用。
    // 收到标题时页面头部刚解析完，不用等图片全部加载，网页能更早用上 carai
    LaunchedEffect(bridge, state.web.url, state.web.title, state.web.loading) {
        if (target == null || html == null && state.web.url.isEmpty()) return@LaunchedEffect
        val before = state.site
        bridge.onPage(state.web.url)
        state.site = bridge.site
        // 换了网站，前一个网站设置的标题作废
        if (before != bridge.site) state.customTitle = ""
        // 从允许的网站一路点到了被禁止的网站
        if (bridge.site.blocked) { state.web.stop(); state.blocked = UiStrings.now.unsupportedLink }
    }

    Box(modifier) {
        val start = target
        val blocked = state.blocked
        val error = state.web.error
        if (start != null && blocked == null) {
            AppWebView(
                start, Modifier.fillMaxSize(), state.web, html = html,
                onMessage = bridge::onMessage,
                onExternal = { link ->
                    // 离开 App 前先问一句，防止网页自动拉起别的应用
                    scope.launch {
                        if (!active()) return@launch
                        val s = UiStrings.now
                        if (overlay.confirm(s.leaveApp, s.leaveAppHint(link.take(80)), s.open) && !Kit.core.system.openUrl(link)) overlay.toast(s.cannotOpenLink)
                    }
                },
            )
        }
        when {
            blocked != null -> Failure(blocked, null)
            error != null -> if (error.code == WEB_NOT_ALLOWED) Failure(error.message, null) else Failure(UiStrings.current.webLoadFailed, state.web::reload)
            start != null -> WebProgress(state.web)
        }
    }
}

@Composable
private fun Failure(text: String, onRetry: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().background(AppColors.pageBg), contentAlignment = Alignment.Center) { ErrorView(text, onRetry = onRetry) }
}

/** 加载条：先走到 10% 让人立刻看到反馈，加载完淡出 */
@Composable
private fun WebProgress(web: WebViewState) {
    val value by animateFloatAsState(if (web.loading) maxOf(0.1f, web.progress) else 1f, tween(AppMotion.NORMAL))
    val alpha by animateFloatAsState(if (web.loading) 1f else 0f, tween(AppMotion.SLOW))
    if (alpha > 0f) Box(Modifier.fillMaxWidth(value).height(2.dp).graphicsLayer { this.alpha = alpha }.background(AppColors.brand))
}
