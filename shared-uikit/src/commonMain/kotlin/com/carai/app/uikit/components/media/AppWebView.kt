package com.carai.app.uikit.components.media

import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.core.router.LinkSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.util.WebAction
import com.carai.app.core.util.WebUrlRules
import com.carai.app.uikit.router.Router
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier

/** 主文档加载失败的原因 */
@Immutable
data class WebError(val code: Int, val message: String, val url: String)

/**
 * 网页的状态与控制：
 * ```
 * val web = rememberWebViewState()
 * AppWebView("https://example.com", Modifier.weight(1f).fillMaxWidth(), web)
 * BackHandler { if (web.canGoBack) web.goBack() else Router.back() }
 * ```
 */
@Stable
class WebViewState {
    var title by mutableStateOf("")
        internal set
    var url by mutableStateOf("")
        internal set
    /** 0–1 */
    var progress by mutableStateOf(0f)
        internal set
    var loading by mutableStateOf(true)
        internal set
    var canGoBack by mutableStateOf(false)
        internal set
    var canGoForward by mutableStateOf(false)
        internal set
    var error by mutableStateOf<WebError?>(null)
        internal set
    internal var view: WebNativeView? = null

    /** 网页进程崩溃后原生视图不可再用，换一个重建 */
    internal var generation by mutableStateOf(0)

    fun reload() {
        val v = view ?: return
        val crashed = error?.code == WEB_CRASHED
        error = null
        progress = 0f
        loading = true
        if (crashed) generation++ else v.call("reload")
    }
    fun goBack() { error = null; view?.call("goBack") }
    fun goForward() { error = null; view?.call("goForward") }
    fun stop() { view?.call("stop") }

    /** 执行一段 JS，[onResult] 收到表达式的值（字符串原样返回，其他类型为 JSON 文本；无返回值为空串） */
    fun evaluate(script: String, onResult: (String) -> Unit = {}) {
        view?.call("evaluate", script) { onResult(it?.optString("result").orEmpty()) }
    }

    /**
     * 给网页发消息，[json] 必须是合法 JSON。网页这样接收：
     * `window.addEventListener('carai', e => console.log(e.detail))`
     */
    fun postMessage(json: String) = evaluate("window.dispatchEvent(new CustomEvent('carai',{detail:JSON.parse(${jsString(json)})}))")
}

private const val WEB_CRASHED = -2

/** [WebError.code]：入口地址不符合规则，重试没有意义 */
const val WEB_NOT_ALLOWED = -1

@Composable
fun rememberWebViewState(): WebViewState = remember { WebViewState() }

/**
 * 内嵌网页。默认只在当前网页里打开 https 地址；`carai://` 交给 [Router]，拨号、地图等外部链接交给 [onExternal]，
 * `file://`、`javascript:`、`intent:` 等一律拦截。
 *
 * 网页给 App 发消息：`window.CarAI.postMessage(JSON.stringify({type: 'close'}))`，参数必须是字符串。
 * ```
 * AppWebView(url, Modifier.fillMaxSize(), web, onMessage = { json -> handle(json) }, onExternal = { system.openUrl(it) })
 * AppWebView(url, modifier, web, rules = WebUrlRules(allowedHosts = listOf("example.com")))   // 只允许自家域名
 * ```
 * @param html 直接显示一段 HTML（富文本详情），优先于 [url]；请确保内容可信
 * @param onMessage 只会收到 [rules] 允许的页面发来的消息
 * @param modifier 必须有明确的宽高，网页不会按内容撑高
 */
@Composable
fun AppWebView(
    url: String,
    modifier: Modifier = Modifier,
    state: WebViewState = rememberWebViewState(),
    html: String? = null,
    rules: WebUrlRules = remember { WebUrlRules() },
    onMessage: (json: String) -> Unit = {},
    onExternal: (url: String) -> Unit = {},
) {
    val message by rememberUpdatedState(onMessage)
    val external by rememberUpdatedState(onExternal)
    val currentRules by rememberUpdatedState(rules)
    val isHtml by rememberUpdatedState(html != null)
    fun open(target: String) {
        when (currentRules.classify(target)) {
            // 网页内容不可信，只能打开对外开放的页面
            WebAction.APP -> Router.openUrl(target, LinkSource.H5)
            WebAction.EXTERNAL -> external(target)
            WebAction.LOAD, WebAction.BLOCKED -> Unit
        }
    }
    // 入口地址本身就不能就地打开时（如直接传了 http 或白名单外的地址），给出明确的错误，不留白屏
    val allowed = html != null || rules.classify(url) == WebAction.LOAD
    LaunchedEffect(url, allowed) {
        if (!allowed) { state.loading = false; state.error = WebError(WEB_NOT_ALLOWED, UiStrings.now.unsupportedLink, url) }
    }
    DisposableEffect(state) { onDispose { state.view = null } }
    if (!allowed) { Box(modifier); return }
    key(state.generation) {
        MakeKuiklyComposeNode<WebNativeView>(
            { WebNativeView() },
            modifier,
            viewInit = {
                state.view = this
                getViewEvent().run {
                    on("onProgress") { state.progress = it.optDouble("progress").toFloat().coerceIn(0f, 1f) }
                    on("onState") {
                        val loading = it.optBoolean("loading")
                        // 开始新的一次加载时清掉上一次的错误
                        if (loading && !state.loading) state.error = null
                        state.loading = loading
                        state.url = it.optString("url")
                        state.title = it.optString("title")
                        state.canGoBack = it.optBoolean("canGoBack")
                        state.canGoForward = it.optBoolean("canGoForward")
                    }
                    on("onError") {
                        state.loading = false
                        state.error = WebError(it.optInt("code"), it.optString("message"), it.optString("url"))
                    }
                    on("onMessage") {
                        val from = it.optString("url")
                        if (isHtml || currentRules.classify(from) == WebAction.LOAD) message(it.optString("data"))
                    }
                    on("onOpenUrl") { open(it.optString("url")) }
                }
            },
            viewUpdate = { v ->
                v.getViewAttr().run {
                    rules(rules.allowedHosts.joinToString(","), rules.allowHttp)
                    if (html != null) html(html) else url(url)
                }
            },
        )
    }
}

/** 转成可以安全拼进脚本的 JS 字符串字面量 */
internal fun jsString(s: String): String = buildString {
    append('"')
    s.forEach { c ->
        when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            // 控制字符、行分隔符会让脚本语法错误；< 防止拼进 HTML 时提前闭合 script
            c < ' ' || c == '\u2028' || c == '\u2029' || c == '<' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}
