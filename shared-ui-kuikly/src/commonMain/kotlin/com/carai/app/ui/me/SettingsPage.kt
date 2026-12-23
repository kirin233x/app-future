package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.agreement.Agreements
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 设置：主题、语言、协议、缓存、退出登录 */
@Page(Pages.SETTINGS)
internal class SettingsPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val mode by graph.core.theme.mode.collectAsState()
        val ui = UiStrings.current
        val s = SettingsTexts.current()
        val language by graph.core.i18n.selected.collectAsState()
        val session by graph.sessionManager.state.collectAsState()
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(s.title, topInset)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    AppCard(s.appearance) {
                        SegmentedControl(ThemeMode.entries.map(s::themeMode), ThemeMode.entries.indexOf(mode), Modifier.fillMaxWidth()) { graph.core.theme.setMode(ThemeMode.entries[it]) }
                    }
                }
                item {
                    AppCard(s.privacy) {
                        Agreements.all.forEach { a ->
                            ListItem(a.title, onClick = { Router.open(Pages.AGREEMENT, mapOf("id" to a.id, "view" to 1)) })
                            AppDivider()
                        }
                        ListItem(s.revokePrivacy, onClick = {
                            scope.launch {
                                if (overlay.confirm(s.revokeTitle, s.revokeMessage, confirmText = s.revoke, cancelText = ui.cancel, destructive = true)) {
                                    graph.agreements.revoke(Agreements.PRIVACY)
                                    Router.back()
                                }
                            }
                        })
                    }
                }
                item {
                    AppCard(s.general) {
                        ListItem(s.language, language?.nativeName ?: s.followSystem, onClick = {
                            scope.launch {
                                val options = listOf<AppLanguage?>(null) + AppLanguage.entries
                                val i = overlay.actionSheet(options.map { SheetAction(it?.nativeName ?: s.followSystem) }, s.language) ?: return@launch
                                graph.core.i18n.select(options[i])
                            }
                        })
                        AppDivider()
                        ListItem(s.systemPermissions, onClick = { graph.core.system.openAppSettings() })
                        AppDivider()
                        ListItem(s.clearCache, onClick = { graph.core.cache.clear(); overlay.toast(s.cleared) })
                        AppDivider()
                        ListItem(s.version, graph.core.device.appVersion.ifEmpty { "-" }, showArrow = false)
                    }
                }
                if (session != null) item {
                    AppButton(s.signOut, Modifier.fillMaxWidth(), danger = true) {
                        scope.launch {
                            if (overlay.confirm(s.signOutTitle, destructive = true, confirmText = s.signOut, cancelText = ui.cancel)) {
                                graph.logout()
                                Router.back()
                            }
                        }
                    }
                }
            }
        }
    }
}
