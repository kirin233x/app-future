package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.LinkSource
import com.carai.app.core.scan.ScanContent
import com.carai.app.domain.AppGraph
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch

/**
 * 扫一扫：本 App 链接走路由（只能打开对外开放的页面），网页在应用内打开（不认识的网站先确认），车架号去绑车，其余显示内容。
 * ```
 * val scan = rememberScanner(graph)
 * AppIconButton(AppIcons.SCAN, "扫一扫") { scan() }
 * ```
 */
@Composable
internal fun rememberScanner(graph: AppGraph): () -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("scan")
    return { scope.launch { scanCode(graph, overlay)?.let { handle(graph, overlay, it) } } }
}

/** 只取扫码结果；失败时已提示，返回 null */
internal suspend fun scanCode(graph: AppGraph, overlay: OverlayController): ScanContent? = when (val r = graph.core.scanner.scan()) {
    is AppResult.Success -> r.value
    is AppResult.Failure -> {
        val e = r.error
        when {
            e is AppError.Cancelled -> Unit
            e is AppError.PermissionDenied && e.permanent ->
                if (overlay.confirm(tr("需要相机权限", "Camera access needed"), tr("请在系统设置中允许 CarAI 使用相机", "Allow CarAI to use the camera in system settings"), confirmText = tr("去设置", "Open settings"))) graph.core.system.openAppSettings()
            else -> overlay.toast(e.userMessage)
        }
        null
    }
}

private suspend fun handle(graph: AppGraph, overlay: OverlayController, content: ScanContent) {
    when (content) {
        is ScanContent.Vin -> Router.push(Pages.BIND_VEHICLE, mapOf("vin" to content.raw))
        is ScanContent.Text -> if (overlay.confirm(tr("扫码结果", "Scan result"), content.raw, confirmText = tr("复制", "Copy"))) graph.core.system.copyToClipboard(content.raw)
        is ScanContent.Link -> when {
            Router.openUrl(content.raw, LinkSource.SCAN) -> Unit
            // 陌生二维码是钓鱼的常见入口：按扫码入口的规则打开，不认识的网站先问用户，且拿不到登录态
            content.raw.startsWith("http", ignoreCase = true) && Router.openWeb(content.raw, scene = WebScenes.SCAN.id) -> Unit
            else -> overlay.toast(tr("暂不支持这个二维码", "This code isn't supported yet"))
        }
    }
}
