package com.carai.app.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.json.asString
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.path
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.ErrorView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.media.AppWebView
import com.carai.app.uikit.components.media.WEB_NOT_ALLOWED
import com.carai.app.uikit.components.media.WebViewState
import com.carai.app.uikit.components.media.rememberWebViewState
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/**
 * 通用网页：`Router.open(Pages.WEB, mapOf("url" to "https://…", "title" to "活动"))`。
 * 不传 title 时显示网页自己的标题；返回键与左上角返回先退网页历史，关闭按钮直接离开。
 *
 * 网页可调用 `window.CarAI.postMessage(JSON.stringify({type}))`：
 * `{type:'close'}` 关闭页面，`{type:'toast', text}` 提示，`{type:'open', url:'carai://…'}` 打开 App 页面。
 */
@Page(Pages.WEB)
internal class WebPage : AppPage() {
    @Composable
    override fun Content() {
        val web = rememberWebViewState()
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val fixedTitle = remember { params.optString("title") }
        val back = { if (web.canGoBack) web.goBack() else Router.back() }
        BackHandler { back() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            WebTopBar(fixedTitle.ifEmpty { web.title }, topInset, showClose = web.canGoBack, onBack = back)
            Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = bottomInset.dp)) {
                AppWebView(
                    params.optString("url"),
                    Modifier.fillMaxSize(),
                    web,
                    onMessage = { json ->
                        val msg = parseJsonOrNull(json)
                        when (msg?.path("type").asString()) {
                            "close" -> Router.back()
                            "toast" -> msg?.path("text").asString()?.let(overlay::toast)
                            "open" -> msg?.path("url").asString()?.takeIf { it.startsWith("carai://") }?.let { Router.openUrl(it) }
                        }
                    },
                    onExternal = { url ->
                        // 离开 App 前先问一句，防止网页自动拉起别的应用
                        scope.launch {
                            if (overlay.confirm("离开当前应用", "即将用其他应用打开：\n${url.take(80)}", "打开") && !graph.core.system.openUrl(url)) overlay.toast("没有可以打开的应用")
                        }
                    },
                )
                val error = web.error
                if (error != null) {
                    Box(Modifier.fillMaxSize().background(AppColors.pageBg), contentAlignment = Alignment.Center) {
                        ErrorView(if (error.code == WEB_NOT_ALLOWED) error.message else "网页打不开，请检查网络后重试", onRetry = if (error.code == WEB_NOT_ALLOWED) null else web::reload)
                    }
                } else WebProgress(web)
            }
        }
    }
}

/** 加载条：先走到 10% 让人立刻看到反馈，加载完淡出 */
@Composable
private fun WebProgress(web: WebViewState) {
    val value by animateFloatAsState(if (web.loading) maxOf(0.1f, web.progress) else 1f, tween(AppMotion.NORMAL))
    val alpha by animateFloatAsState(if (web.loading) 1f else 0f, tween(AppMotion.SLOW))
    if (alpha > 0f) Box(Modifier.fillMaxWidth(value).height(2.dp).graphicsLayer { this.alpha = alpha }.background(AppColors.brand))
}

@Composable
private fun WebTopBar(title: String, topInset: Float, showClose: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppColors.cardBg).padding(top = topInset.dp).height(AppDimens.topBarHeight).padding(horizontal = AppDimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左右各留两个按钮的宽度，标题才能始终居中
        Row(Modifier.width(AppDimens.touchTarget * 2)) {
            BarButton(AppIcons.BACK, onBack)
            if (showClose) BarButton(AppIcons.CLOSE) { Router.back() }
        }
        Text(
            title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.width(AppDimens.touchTarget * 2))
    }
}

@Composable
private fun BarButton(icon: IconData, onClick: () -> Unit) {
    Box(Modifier.size(AppDimens.touchTarget).clickable { onClick() }, contentAlignment = Alignment.Center) { AppIcon(icon, size = AppDimens.iconL) }
}
