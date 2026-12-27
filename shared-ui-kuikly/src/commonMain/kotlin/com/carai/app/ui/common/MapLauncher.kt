package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.location.MapNavigation
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.contract.Place
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch

/**
 * 导航到某地：列出已安装的地图 App 供选择，都没装时用网页版。
 * 有可以控制的车时多一项「发送到车」；[sendToCar] = false 用于去找车，不能把车导航到它自己那里
 */
@Composable
internal fun rememberMapLauncher(graph: AppGraph, sendToCar: Boolean = true): (place: Place) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    return remember(graph, overlay, scope, sendToCar) {
        { place ->
            scope.launch {
                val name = place.name
                val (lat, lng) = place.gcj02
                val system = graph.core.system
                val apps = MapNavigation.apps(graph.core.device.platform, lat, lng, name).filter { system.canOpenUrl(it.url) }
                // 只看已经加载好的车库：为了多一个选项去等接口，会拖慢导航
                val car = if (sendToCar) graph.carApi.destinationTarget() else null
                val send = listOfNotNull(car?.let { SheetAction(i18n("common_send_to_car"), icon = AppIcons.CAR, description = i18n("common_open_on_vehicle", it.name)) })
                val index = if (apps.isEmpty() && send.isEmpty()) -1 else {
                    val maps = if (apps.isEmpty()) listOf(SheetAction(i18n("common_web_map"))) else apps.map { SheetAction(it.name) }
                    (overlay.actionSheet(send + maps, i18n("common_navigate_to", name)) ?: return@launch) - send.size
                }
                if (index < 0 && send.isNotEmpty()) {
                    overlay.withLoading { graph.carApi.sendDestination(place) }
                        .onSuccess { overlay.toast(i18n("common_sent_to_vehicle")) }.onFailure { overlay.showError(it) }
                    return@launch
                }
                val url = apps.getOrNull(index)?.url ?: MapNavigation.webFallback(lat, lng, name)
                if (!system.openUrl(url)) overlay.toast(i18n("common_map_unavailable"))
            }
        }
    }
}
