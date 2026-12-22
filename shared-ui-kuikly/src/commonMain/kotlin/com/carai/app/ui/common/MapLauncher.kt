package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.location.MapNavigation
import com.carai.app.domain.AppGraph
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import kotlinx.coroutines.launch

/** 导航到某地：列出已安装的地图 App 供选择，都没装时用网页版。坐标为 GCJ-02 */
@Composable
internal fun rememberMapLauncher(graph: AppGraph): (lat: Double, lng: Double, name: String) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    return remember(graph, overlay, scope) {
        { lat, lng, name ->
            scope.launch {
                val system = graph.core.system
                val apps = MapNavigation.apps(graph.core.device.platform, lat, lng, name).filter { system.canOpenUrl(it.url) }
                val url = if (apps.isEmpty()) MapNavigation.webFallback(lat, lng, name) else {
                    val index = overlay.actionSheet(apps.map { SheetAction(it.name) }, "选择地图") ?: return@launch
                    apps[index].url
                }
                if (!system.openUrl(url)) overlay.toast("无法打开地图")
            }
        }
    }
}
