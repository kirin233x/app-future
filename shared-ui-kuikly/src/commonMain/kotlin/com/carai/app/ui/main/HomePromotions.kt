package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.core.update.UpdateState
import com.carai.app.domain.web.WebScenes
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.domain.promotion.Promotion
import com.carai.app.domain.promotion.SplashContent
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SplashScreen
import com.carai.app.uikit.components.imagePopup
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.router.rememberLinkOpener

/** 盖在主页上的开屏内容，图片是上次启动时下载好的。展示什么由 `graph.promotions` 决定 */
@Composable
internal fun HomeSplash(graph: AppGraph, content: SplashContent, topInset: Float, bottomInset: Float, onFinish: () -> Unit) {
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    val p = content.promotion
    LaunchedEffect(Unit) { graph.core.tracker.exposure("splash", p.trackParams()) }
    SplashScreen(
        localImageUrl(content.imagePath), onFinish, p.seconds, p.isAd, p.title, topInset, bottomInset,
        onSkip = { graph.core.tracker.click("splash_skip", p.trackParams()) },
        onOpen = if (p.link.isEmpty()) null else ({
            graph.core.tracker.click("splash", p.trackParams())
            openLink(p.link)
        }),
    )
}

/** 首页活动弹窗，一次启动最多一个。优先级最低，给升级提示和用户自己的操作让位；轮到它时已经过期、或必须升级的不弹 */
@Composable
internal fun HomePopup(graph: AppGraph) {
    val overlay = LocalOverlay.current
    val openLink by rememberUpdatedState(rememberLinkOpener(WebScenes.ACTIVITY.id))
    val popup by graph.promotions.popup.collectAsState()
    LaunchedEffect(popup?.id) {
        val p = popup ?: return@LaunchedEffect
        val opened = overlay.imagePopup(
            p.imageUrl, p.isAd, p.title,
            valid = { graph.promotions.canShow(p) && graph.updates.check(graph.remoteConfig[Flags.UPDATE]) !is UpdateState.Required },
            onShown = {
                graph.promotions.onPopupShown(p)
                graph.core.tracker.exposure("home_popup", p.trackParams())
            },
        )
        // 关掉之后才清掉，否则状态一变这个协程会被取消，弹窗跟着消失
        graph.promotions.onPopupClosed()
        if (opened) {
            graph.core.tracker.click("home_popup", p.trackParams())
            if (p.link.isNotEmpty()) openLink(p.link)
        }
    }
}

private fun Promotion.trackParams() = mapOf("id" to id)
