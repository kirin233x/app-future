package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.core.i18n.tr
import com.carai.app.core.update.UpdateInfo
import com.carai.app.core.update.UpdateState
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import kotlinx.coroutines.flow.collectLatest

/** 主页的升级提示：远程配置到达或变化时检查一次 */
@Composable
internal fun UpdatePrompt(graph: AppGraph) {
    val overlay = LocalOverlay.current
    LaunchedEffect(Unit) {
        graph.remoteConfig.flow(Flags.UPDATE).collectLatest { info ->
            val state = graph.updates.check(info)
            if (state is UpdateState.Available && !graph.updates.shouldRemind(info)) return@collectLatest
            showUpdate(graph, overlay, state)
        }
    }
}

/** 弹出升级框；强制升级不能关闭，从商店返回后继续拦住 */
internal suspend fun showUpdate(graph: AppGraph, overlay: OverlayController, state: UpdateState) {
    when (state) {
        UpdateState.UpToDate -> Unit
        is UpdateState.Available ->
            if (ask(overlay, tr("发现新版本 ${state.info.latest}", "Version ${state.info.latest} is available"), state.info, cancelText = tr("以后再说", "Later"))) graph.core.system.openUrl(state.info.url)
            else graph.updates.postpone(state.info)
        is UpdateState.Required -> while (true) {
            if (ask(overlay, tr("需要升级到 ${state.info.latest}", "Please update to ${state.info.latest}"), state.info, cancelText = null)) graph.core.system.openUrl(state.info.url)
        }
    }
}

private suspend fun ask(overlay: OverlayController, title: String, info: UpdateInfo, cancelText: String?): Boolean =
    overlay.confirm(title, info.notes.ifBlank { tr("建议升级到最新版本", "We recommend updating to the latest version") }, confirmText = tr("去升级", "Update"), cancelText = cancelText)
