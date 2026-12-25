package com.carai.app.android.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import com.tencent.kuikly.core.render.android.export.KuiklyRenderCallback
import org.json.JSONTokener

/** 内嵌网页（共享层 AppWebView 的 Android 落地）。协议见 docs/modules/native-view.md，改动需三端同步 */
@SuppressLint("SetJavaScriptEnabled")
class KRAppWebView(context: Context) : FrameLayout(context), IKuiklyRenderViewExport {
    private val main = Handler(Looper.getMainLooper())
    private val events = HashMap<String, KuiklyRenderCallback>()
    private var allowedHosts = emptyList<String>()
    private var allowHttp = false
    private var pending: Runnable? = null
    private var loading = false
    private var isHtml = false
    // JS 线程不能读 WebView.getUrl()，在主线程缓存
    private var currentUrl = ""
    private var web: WebView? = WebView(context).also { w ->
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            // 跟随系统字体大小会撑破 H5 布局
            textZoom = 100
        }
        w.setBackgroundColor(Color.TRANSPARENT)
        w.webViewClient = Client()
        w.webChromeClient = Chrome()
        w.addJavascriptInterface(Bridge(), "CarAI")
        // 不支持下载，交给共享层决定（通常转系统浏览器）
        w.setDownloadListener { url, _, _, _, _ -> emit("onOpenUrl", mapOf("url" to url)) }
        addView(w, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    @VisibleForTesting
    internal var windowInsets: () -> WindowInsetsCompat? = { ViewCompat.getRootWindowInsets(this) }

    init {
        // 不用 OnApplyWindowInsetsListener：外层的系统布局会先把键盘信息吃掉，传不到这里。动画回调不受影响
        ViewCompat.setWindowInsetsAnimationCallback(this, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onProgress(insets: WindowInsetsCompat, running: List<WindowInsetsAnimationCompat>) = insets
            override fun onEnd(animation: WindowInsetsAnimationCompat) = avoidKeyboard()
        })
    }

    /**
     * 宿主窗口不随键盘缩放（adjustNothing），这里把被键盘挡住的部分让出来，网页变矮后会自己把输入框滚到可见处。
     * Android 11 以下系统不告诉我们键盘高度，保持原样。
     */
    private fun avoidKeyboard() {
        val keyboard = windowInsets()?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val at = IntArray(2).also(::getLocationInWindow)
        val below = rootView.height - (at[1] + height)
        val covered = if (keyboard == 0) 0 else (keyboard - below).coerceIn(0, height)
        if (covered != paddingBottom) setPadding(0, 0, 0, covered)
    }

    @Suppress("UNCHECKED_CAST")
    override fun setProp(propKey: String, propValue: Any): Boolean = when (propKey) {
        "allowedHosts" -> { allowedHosts = propValue.toString().split(',').map { it.trim().lowercase().trim('.') }.filter { it.isNotEmpty() }; true }
        "allowHttp" -> { allowHttp = propValue.toString() == "1"; true }
        "url" -> { load { isHtml = false; it.loadUrl(propValue.toString()) }; true }
        "html" -> { load { isHtml = true; it.loadDataWithBaseURL("about:blank", propValue.toString(), "text/html", "utf-8", null) }; true }
        "onProgress", "onState", "onError", "onMessage", "onOpenUrl" -> { events[propKey] = propValue as KuiklyRenderCallback; true }
        else -> super.setProp(propKey, propValue)
    }

    /** 等同一批属性都设置完再加载，保证规则与回调已经就绪 */
    private fun load(block: (WebView) -> Unit) {
        pending?.let(main::removeCallbacks)
        pending = Runnable { web?.let(block) }.also { main.post(it) }
    }

    override fun call(method: String, params: String?, callback: KuiklyRenderCallback?): Any? {
        val w = web ?: return null
        when (method) {
            "reload" -> w.reload()
            "stop" -> w.stopLoading()
            "goBack" -> if (w.canGoBack()) w.goBack()
            "goForward" -> if (w.canGoForward()) w.goForward()
            "evaluate" -> w.evaluateJavascript(params.orEmpty()) { raw ->
                // 系统返回 JSON 编码后的值；字符串去掉引号，与另外两端一致
                val value = runCatching { JSONTokener(raw ?: "null").nextValue() }.getOrNull()
                callback?.invoke(mapOf("result" to if (raw == null || raw == "null") "" else (value as? String ?: raw)))
            }
            else -> return super.call(method, params, callback)
        }
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        pending?.let(main::removeCallbacks)
        events.clear()
        val w = web ?: return
        web = null
        w.stopLoading()
        w.removeJavascriptInterface("CarAI")
        removeView(w)
        w.destroy()
    }

    private fun emit(name: String, data: Map<String, Any>) { events[name]?.invoke(data) }

    private fun emitState() {
        val w = web ?: return
        currentUrl = w.url.orEmpty()
        emit("onState", mapOf(
            "url" to currentUrl, "title" to w.title.orEmpty().takeIf { it != "about:blank" }.orEmpty(),
            "canGoBack" to w.canGoBack(), "canGoForward" to w.canGoForward(), "loading" to loading,
        ))
    }

    private fun canLoad(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (uri.toString() == "about:blank") return true
        if (scheme != "https" && !(scheme == "http" && allowHttp)) return false
        val host = uri.host?.lowercase() ?: return false
        return allowedHosts.isEmpty() || allowedHosts.any { host == it || host.endsWith(".$it") }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (canLoad(request.url)) return false
            // iframe 里的非网页链接不触发跳转，防止广告自动拉起 App
            if (request.isForMainFrame) emit("onOpenUrl", mapOf("url" to request.url.toString()))
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { loading = true; emitState() }

        override fun onPageFinished(view: WebView, url: String?) { loading = false; emitState() }

        // 单页应用切换路由不触发 onPageStarted，返回按钮状态要在这里更新
        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = emitState()

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) fail(error.errorCode, error.description.toString(), request.url.toString())
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (error.url == view.url || view.url == null) fail(error.primaryError, "证书不可信", error.url)
        }

        // 不处理的话，网页进程崩溃会带着整个 App 一起退出
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            removeView(view)
            view.destroy()
            web = null
            emit("onError", mapOf("code" to -2, "message" to "网页已崩溃", "url" to currentUrl))
            return true
        }

        private fun fail(code: Int, message: String, url: String) {
            loading = false
            emitState()
            emit("onError", mapOf("code" to code, "message" to message, "url" to url))
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = emit("onProgress", mapOf("progress" to newProgress / 100.0))
        override fun onReceivedTitle(view: WebView, title: String?) = emitState()

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
            WebFileChooser.open(context, params, callback)
    }

    /** 注意：addJavascriptInterface 对 iframe 同样可见，来源以主页面地址为准 */
    private inner class Bridge {
        @JavascriptInterface
        fun postMessage(data: String?) {
            main.post { emit("onMessage", mapOf("data" to data.orEmpty(), "url" to if (isHtml && currentUrl.isEmpty()) "about:blank" else currentUrl)) }
        }
    }

    companion object { const val VIEW_NAME = "KRAppWebView" }
}
