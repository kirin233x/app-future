package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import com.carai.app.ui.common.LocalAssistantAnchor
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.UpdatePrompt
import com.carai.app.ui.community.CommunityTab
import com.carai.app.ui.mall.MallTab
import com.carai.app.ui.router.Pages
import com.carai.app.ui.service.ServiceTab
import com.carai.app.uikit.components.TabAction
import com.carai.app.uikit.components.TabBarDefaults
import com.carai.app.uikit.components.TabBarStyle
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.components.TabScaffold
import com.carai.app.uikit.components.overlay.OverlayAnchor
import com.carai.app.uikit.components.overlay.overlayAnchor
import com.carai.app.uikit.components.overlay.rememberOverlayAnchor
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.annotations.Page

/** 主页的一个 Tab。业务拆成 Kuikly 子模块后，各模块提供自己的 MainTab，这里只负责拼装 */
internal class MainTab(
    val key: String,
    val title: () -> String,
    val icon: IconData,
    val content: @Composable (AppGraph, MainInsets, onDark: (Boolean) -> Unit) -> Unit,
)

/** 四个 Tab：增删、排序只改这里。「我的」从各页左上角的头像进（`MeAvatar`），助手是右侧单独的圆钮 */
private val mainTabs = listOf(
    MainTab("community", { i18n("main_community") }, AppIcons.TAB_COMMUNITY) { g, i, _ -> CommunityTab(g, i) },
    MainTab("mall", { i18n("main_shop") }, AppIcons.TAB_MALL) { g, i, _ -> MallTab(g, i) },
    MainTab("car", { i18n("main_car") }, AppIcons.TAB_CAR) { g, i, onDark -> CarHome(g, i, onDark) },
    MainTab("service", { i18n("common_service") }, AppIcons.TAB_SERVICE) { g, i, _ -> ServiceTab(g, i) },
)

/** 助手圆钮：点击打开助手，没打开过时有红点 */
@Composable
private fun assistantAction(graph: AppGraph, anchor: OverlayAnchor): TabAction {
    val badge by remember { graph.badges.of(AppBadges.ASSISTANT) }.collectAsState(BadgeValue())
    return TabAction(AppIcons.SPARKLE, i18n("common_assistant"), badge.text, Modifier.overlayAnchor(anchor)) {
        graph.core.tracker.click("main_assistant")
        Router.push(Pages.ASSISTANT)
    }
}

/** App 主页，默认「爱车」。切 Tab 用 `Router.toMain("service")` 或 `carai://home?tab=service` */
@Page(Pages.HOME)
internal class MainPage : AppPage() {
    @Composable
    override fun Content() {
        val agreed by graph.agreements.changes.collectAsState()
        val privacyAccepted = remember(agreed) { graph.agreements.isAccepted(Agreements.PRIVACY) }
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
        val items = mainTabs.map { TabItem(it.key, it.title(), it.icon) }
        val session by graph.sessionManager.state.collectAsState()
        // 头像上的未读数
        LaunchedEffect(session?.loginId) { graph.messageApi.refreshUnread() }
        // 「我的」原来是第五个 Tab，推送和网页里的旧链接还在用 tab=me
        LaunchedEffect(Unit) { if (!isRestored && params.optString("tab") == ME) Router.push(Pages.ME) }
        val assistant = rememberOverlayAnchor()
        val requested by graph.core.router.mainTab.collectAsState()
        // 选中的 Tab 铺着深色海报时，底部导航换成深色
        var tab by remember { mutableStateOf(target ?: "car") }
        var dark by remember { mutableStateOf(emptySet<String>()) }
        TabScaffold(
            items, bottomInset, initialKey = target ?: "car",
            onSelected = { tab = it; graph.core.restore.put(TAB, it) },
            onTabChanged = { graph.core.tracker.click("main_tab", mapOf("tab" to it.key)) },
            requestedKey = requested, onRequestHandled = {
                graph.core.router.consumeMainTab()
                if (requested == ME) Router.push(Pages.ME)
            },
            action = assistantAction(graph, assistant), darkBar = tab in dark,
        ) { key ->
            CompositionLocalProvider(LocalAssistantAnchor provides assistant) { mainTabs.first { it.key == key }.content(graph, insets) { on -> dark = if (on) dark + key else dark - key } }
        }
        splash?.let { HomeSplash(graph, it, topInset, bottomInset) { splash = null } }
    }

    private companion object {
        const val TAB = "main.tab"
        const val ME = "me"
    }
}
