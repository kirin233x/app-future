package com.carai.app.uikit.router

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.page.Kit
import kotlinx.coroutines.launch

/**
 * 打开服务端下发的链接（Banner、宫格入口、消息）：`carai://` 走路由（含全部前置条件校验），http(s) 用系统浏览器，
 * 空链接提示「敬请期待」。
 * ```
 * val openLink = rememberLinkOpener()
 * Banner(items) { openLink(it.link) }
 * ```
 */
@Composable
fun rememberLinkOpener(): (String?) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    return remember(overlay, scope) {
        { url ->
            when {
                url.isNullOrBlank() -> overlay.toast("敬请期待")
                url.startsWith("${Router.core.scheme}://") -> Router.openUrl(url)
                url.startsWith("https://") || url.startsWith("http://") ->
                    scope.launch { if (!Kit.core.system.openUrl(url)) overlay.toast("无法打开链接") }
                else -> overlay.toast("不支持的链接")
            }
        }
    }
}
