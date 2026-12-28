package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.config.Assignment
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.asString
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.AppExperiments
import com.carai.app.domain.genui.OpsCard
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.MeAvatar
import com.carai.app.ui.common.rememberExperiment
import com.carai.app.ui.genui.render.RenderEnv
import com.carai.app.ui.genui.render.RenderNode
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.exposure
import com.carai.app.uikit.util.rememberExposure
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 服务：入口全部由服务端下发，点击按 link 走路由 */
@Composable
internal fun ServiceTab(graph: AppGraph, insets: MainInsets) {
    val home = rememberResource { graph.service.serviceRepository.home() }
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar(i18n("common_service"), insets.top, left = { MeAvatar(graph, Modifier.padding(start = 2.dp)) })
        StateView(home.loadState, onRetry = home::reload) {
            val h = home.value ?: return@StateView
            val list = rememberLazyListState()
            TabBarScrollEffect(list)
            val shown by rememberExperiment(graph, AppExperiments.SERVICE_FLOOR)
            val floor = remember(h, shown.variant) { if (shown.variant == "on") OpsCard.parse(h.floor) else null }
            LaunchedEffect(floor) { if (!floor?.reason.isNullOrEmpty()) graph.core.tracker.track("ops_card_rejected", mapOf("place" to "service", "reason" to floor?.reason)) }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = readablePadding(720.dp, top = 16.dp, bottom = insets.bottom.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (h.notice.isNotEmpty()) item { NoticeBar(h.notice) }
                floor?.card?.let { card -> item(key = "floor") { ServiceFloor(graph, card, shown, insets.bottom.dp, openLink) } }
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
                    CellGroup(i18n("service_support_and_rescue")) {
                        ListItem(i18n("service_roadside_assistance"), icon = AppIcons.RESCUE, iconTint = AppColors.danger, subtitle = i18n("service_rescue_hint"), trailing = {
                            AppButton(i18n("service_call"), variant = ButtonVariant.Danger, size = ButtonSize.Small, icon = AppIcons.PHONE, pill = true) { graph.core.system.dial(h.hotline) }
                        }, showArrow = false)
                        ListItem(i18n("service_online_support"), h.hotline, icon = AppIcons.HEADSET, onClick = { graph.core.system.dial(h.hotline) })
                    }
                }
            }
        }
    }
}

/** 运营楼层：内容后台配置，点击只能打开链接 */
@Composable
private fun ServiceFloor(graph: AppGraph, card: OpsCard, shown: Assignment, bottomInset: Dp, openLink: (String?) -> Unit) {
    val exposure = rememberExposure(card.id, onSeen = { graph.experiments.exposed(shown) }) { graph.core.tracker.exposure("service_floor", mapOf("id" to card.id)) }
    val env = remember(card) {
        RenderEnv({ action, _ ->
            graph.core.tracker.click("service_floor", mapOf("id" to card.id))
            openLink(action.args["link"].asString())
        })
    }
    Box(Modifier.fillMaxWidth().exposure(exposure, card.id, bottomInset)) {
        AppCard { RenderNode(card.root, card.data, env, card.id) }
    }
}
