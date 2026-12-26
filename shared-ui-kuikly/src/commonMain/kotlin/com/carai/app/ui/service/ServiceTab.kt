package com.carai.app.ui.service

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.window.readablePadding
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import com.carai.app.domain.web.WebScenes
import com.carai.app.domain.AppGraph
import com.carai.app.ui.common.MainInsets
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 服务：入口全部由服务端下发，点击按 link 走路由 */
@Composable
internal fun ServiceTab(graph: AppGraph, insets: MainInsets) {
    val home = rememberResource { graph.service.serviceRepository.home() }
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar(tr("服务", "Service"), insets.top, showBack = false)
        StateView(home.loadState, onRetry = home::reload) {
            val h = home.value ?: return@StateView
            val list = rememberLazyListState()
            TabBarScrollEffect(list)
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = readablePadding(720.dp, top = 16.dp, bottom = insets.bottom.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (h.notice.isNotEmpty()) item { NoticeBar(h.notice) }
                h.groups.forEach { group ->
                    item(key = group.title) {
                        AppCard(group.title) {
                            EntryGrid(group.entries.map { EntryItem(it.key, it.title, AppIcons.of(it.icon), badge = it.badge) }) { item ->
                                graph.core.tracker.click("service_entry", mapOf("key" to item.key))
                                openLink(group.entries.first { it.key == item.key }.link)
                            }
                        }
                    }
                }
                if (h.hotline.isNotEmpty()) item {
                    CellGroup(tr("客服与救援", "Support and rescue")) {
                        ListItem(tr("道路救援", "Roadside assistance"), icon = AppIcons.RESCUE, iconTint = AppColors.danger, subtitle = tr("24 小时，事故与抛锚均可呼叫", "24/7 for accidents and breakdowns"), trailing = {
                            AppButton(tr("呼叫", "Call"), variant = ButtonVariant.Danger, size = ButtonSize.Small, icon = AppIcons.PHONE, pill = true) { graph.core.system.dial(h.hotline) }
                        }, showArrow = false)
                        ListItem(tr("在线客服", "Online support"), h.hotline, icon = AppIcons.HEADSET, onClick = { graph.core.system.dial(h.hotline) })
                    }
                }
            }
        }
    }
}
