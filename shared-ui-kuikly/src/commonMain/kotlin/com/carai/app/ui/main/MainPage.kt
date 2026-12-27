package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.badge.BadgeValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.startup.LaunchMode
import com.carai.app.domain.AppBadges
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.ui.agreement.PrivacyGate
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.car.CarTab
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.UpdatePrompt
import com.carai.app.ui.community.CommunityTab
import com.carai.app.ui.mall.MallTab
import com.carai.app.ui.me.MeTab
import com.carai.app.ui.router.Pages
import com.carai.app.ui.service.ServiceTab
import com.carai.app.uikit.components.TabBarDefaults
import com.carai.app.uikit.components.TabBarStyle
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.components.TabScaffold
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.core.annotations.Page

/** 主页的一个 Tab。业务拆成 Kuikly 子模块后，各模块提供自己的 MainTab，这里只负责拼装 */
internal class MainTab(
    val key: String,
    val title: () -> String,
    val icon: IconData,
    /** null 不显示；"" 小红点 */
    val badge: @Composable (AppGraph) -> String? = { null },
    val content: @Composable (AppGraph, MainInsets) -> Unit,
)

/** 五个 Tab：增删、排序只改这里 */
private val mainTabs = listOf(
    MainTab("community", { i18n("main_community") }, AppIcons.TAB_COMMUNITY) { g, i -> CommunityTab(g, i) },
    MainTab("mall", { i18n("main_shop") }, AppIcons.TAB_MALL) { g, i -> MallTab(g, i) },
    MainTab("car", { i18n("main_car") }, AppIcons.TAB_CAR) { g, i -> CarTab(g, i) },
    MainTab("service", { i18n("common_service") }, AppIcons.TAB_SERVICE) { g, i -> ServiceTab(g, i) },
    MainTab("me", { i18n("main_me") }, AppIcons.TAB_ME, badge = { meBadge(it) }) { g, i -> MeTab(g, i) },
)

/** 没登录时红点提示登录，登录后是未读数和新功能 */
@Composable
private fun meBadge(graph: AppGraph): String? {
    val session by graph.sessionManager.state.collectAsState()
    val badge by remember { graph.badges.of(AppBadges.ME) }.collectAsState(BadgeValue())
    return badge.text ?: if (session == null) "" else null
}

/** App 主页，默认「爱车」。切 Tab 用 `Router.toMain("service")` 或 `carai://home?tab=service` */
@Page(Pages.HOME)
internal class MainPage : AppPage() {
    @Composable
    override fun Content() {
        val accepted by graph.agreements.accepted.collectAsState()
        val privacyAccepted = remember(accepted) { graph.agreements.isAccepted(Agreements.PRIVACY) }
        if (!privacyAccepted) {
            PrivacyGate(graph, topInset, bottomInset)
            return
        }
        val mode by graph.core.launchGuard.mode.collectAsState()
        if (mode == LaunchMode.SAFE) {
            SafeHome(graph, topInset, bottomInset)
            return
        }
        // 链接要去的 Tab 优先，其次是被系统回收前停留的
        val target = remember { listOf(params.optString("tab"), graph.core.restore.take(TAB)).firstOrNull { key -> mainTabs.any { it.key == key } } }
        // 有目标 Tab 的（外部链接、快捷方式、恢复）不展示开屏，直接到用户要去的地方
        var splash by remember { mutableStateOf(if (target == null) graph.promotions.takeSplash() else null) }
        if (splash == null) {
            UpdatePrompt(graph)
            HomePopup(graph)
        }
        val insets = MainInsets(topInset, TabBarDefaults.contentBottom(TabBarStyle.FLOATING, bottomInset, LocalWindowInfo.current.navPlacement))
        val items = mainTabs.map { TabItem(it.key, it.title(), it.icon, badge = it.badge(graph)) }
        val requested by graph.core.router.mainTab.collectAsState()
        TabScaffold(
            items, bottomInset, initialKey = target ?: "car",
            onSelected = { graph.core.restore.put(TAB, it) },
            onTabChanged = { graph.core.tracker.click("main_tab", mapOf("tab" to it.key)) },
            requestedKey = requested, onRequestHandled = graph.core.router::consumeMainTab,
        ) { key ->
            mainTabs.first { it.key == key }.content(graph, insets)
        }
        splash?.let { HomeSplash(graph, it, topInset, bottomInset) { splash = null } }
    }

    private companion object { const val TAB = "main.tab" }
}
