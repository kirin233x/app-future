package com.carai.app.uikit.router

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.router.LinkSource
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.page.Kit
import kotlinx.coroutines.launch

/**
 * 打开服务端下发的链接（Banner、宫格入口、消息）：本 App 的链接走路由（含全部前置条件校验），
 * 其他 https 在应用内打开，http 交给系统浏览器，空链接提示「敬请期待」。
 * ```
 * val openLink = rememberLinkOpener()
 * Banner(items) { openLink(it.link) }
 * ```
 * @param scene 网页入口名，见 [Router.openWeb]
 * @param source 链接不是自家服务端给的（用户发的、扫码得到的）时传对应来源，只能打开对外开放的页面
 */
@Composable
fun rememberLinkOpener(scene: String = "", source: LinkSource = LinkSource.APP): (String?) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    return remember(overlay, scope, scene, source) {
        { url ->
            when {
                url.isNullOrBlank() -> overlay.toast(UiStrings.now.comingSoon)
                Router.openUrl(url, source) -> Unit
                url.startsWith("https://") && Router.openWeb(url, scene = scene) -> Unit
                url.startsWith("https://") || url.startsWith("http://") ->
                    scope.launch { if (!Kit.core.system.openUrl(url)) overlay.toast(UiStrings.now.cannotOpenLink) }
                else -> overlay.toast(UiStrings.now.unsupportedLink)
            }
        }
    }
}
