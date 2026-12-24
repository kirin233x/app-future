package com.carai.app.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.media.WebContainer
import com.carai.app.uikit.components.media.rememberWebContainerState
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/**
 * 通用网页：`Router.openWeb("https://…", title = "活动", scene = WebScenes.ACTIVITY.id)`。
 * 不传 title 时显示网页自己的标题；返回键与左上角返回先退网页历史，关闭按钮直接离开。
 * 要拿网页的结果用 `Router.pushForResult<String>(Pages.WEB, …)`，值是网页 `page.close({result})` 传来的 JSON。
 */
@Page(Pages.WEB)
internal class WebPage : AppPage() {
    @Composable
    override fun Content() {
        val state = rememberWebContainerState()
        val web = state.web
        val fixedTitle = remember { params.optString("title") }
        val scene = remember { params.optString("scene") }
        val canShare = remember(scene) { graph.web.sceneOf(scene).share }
        val back = { if (web.canGoBack) web.goBack() else Router.back() }
        BackHandler { back() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            val title = state.customTitle.ifEmpty { fixedTitle }.ifEmpty { state.title }
            AppTopBar(
                title, topInset, onBack = back, subtitle = state.hostHint,
                actions = buildList {
                    if (canShare && state.blocked == null) add(TopBarAction("分享", AppIcons.SHARE) { graph.core.system.share(title, web.url.ifEmpty { params.optString("url") }) })
                    if (web.canGoBack) add(TopBarAction("关闭", AppIcons.CLOSE) { Router.back() })
                },
            )
            WebContainer(
                graph.web, params.optString("url"), Modifier.weight(1f).fillMaxWidth().padding(bottom = bottomInset.dp), state,
                scene = scene, isActive = { isPageVisible }, onClose = { Router.back(it) },
            )
        }
    }
}
