package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.core.location.MapNavigation
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.vehicle.Destination
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.allows
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.icons.AppIcons
import kotlinx.coroutines.launch

/**
 * 导航到某地：列出已安装的地图 App 供选择，都没装时用网页版。坐标为 GCJ-02。
 * 有可以控制的车时多一项「发送到车」；[sendToCar] = false 用于去找车，不能把车导航到它自己那里
 */
@Composable
internal fun rememberMapLauncher(graph: AppGraph, sendToCar: Boolean = true): (lat: Double, lng: Double, name: String) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    return remember(graph, overlay, scope, sendToCar) {
        { lat, lng, name ->
            scope.launch {
                val system = graph.core.system
                val apps = MapNavigation.apps(graph.core.device.platform, lat, lng, name).filter { system.canOpenUrl(it.url) }
                // 只看已经加载好的车库：为了多一个选项去等接口，会拖慢导航
                val car = graph.vehicles.garage.value.current?.takeIf { sendToCar && it.allows(SharePermission.CONTROL) }
                val send = listOfNotNull(car?.let { SheetAction("发送到车", icon = AppIcons.CAR, description = "在「${it.name}」的车机上打开导航") })
                val index = if (apps.isEmpty() && send.isEmpty()) -1 else {
                    val maps = if (apps.isEmpty()) listOf(SheetAction("网页地图")) else apps.map { SheetAction(it.name) }
                    (overlay.actionSheet(send + maps, "导航到「$name」") ?: return@launch) - send.size
                }
                if (index < 0 && send.isNotEmpty()) {
                    overlay.withLoading { graph.vehicles.sendDestination(Destination(name, lat, lng)) }
                        .onSuccess { overlay.toast("已发送，上车后在车机上确认") }.onFailure { overlay.toast(it.userMessage) }
                    return@launch
                }
                val url = apps.getOrNull(index)?.url ?: MapNavigation.webFallback(lat, lng, name)
                if (!system.openUrl(url)) overlay.toast("无法打开地图")
            }
        }
    }
}
