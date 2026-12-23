package com.carai.app.ui.me

import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.window.readablePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppResult
import com.carai.app.core.update.UpdateState
import com.carai.app.domain.config.Flags
import com.carai.app.ui.main.showUpdate
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.agreement.Agreements
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppSkins
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 设置：外观（深浅色 / 主题色 / 字号）、语言、协议与隐私、通用、退出登录 */
@Page(Pages.SETTINGS)
internal class SettingsPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope("settings")
        val theme = graph.core.theme
        val mode by theme.mode.collectAsState()
        val fontSize by theme.fontSize.collectAsState()
        val language by graph.core.i18n.selected.collectAsState()
        val session by graph.sessionManager.state.collectAsState()
        val reduceMotion by theme.reduceMotion.collectAsState()
        val updateInfo = remember { graph.remoteConfig[Flags.UPDATE] }
        val update = remember { graph.updates.check(updateInfo) }
        var notify by remember { mutableStateOf(false) }
        // 从系统设置返回后重新读取
        val foreground by graph.core.lifecycle.foreground.collectAsState()
        LaunchedEffect(foreground) { if (foreground) notify = graph.core.notifications.isAllowed() }
        val ui = UiStrings.current
        val s = SettingsTexts.current()

        /** 单选菜单，返回选中下标 */
        fun choose(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
            scope.launch {
                overlay.actionSheet(options.mapIndexed { i, text -> SheetAction(text, selected = i == selected) }, title)?.let(onSelect)
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(s.title, topInset)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "appearance") {
                    CellGroup(s.appearance) {
                        SegmentedControl(ThemeMode.entries.map(s::themeMode), ThemeMode.entries.indexOf(mode), Modifier.fillMaxWidth().padding(vertical = 12.dp)) { theme.setMode(ThemeMode.entries[it]) }
                        ListItem(s.skin, icon = AppIcons.PALETTE, showArrow = false, trailing = { SkinDots() })
                        ListItem(s.fontSize, s.fontSizeMode(fontSize), icon = AppIcons.TEXT, onClick = {
                            choose(s.fontSize, FontSizeMode.entries.map(s::fontSizeMode), FontSizeMode.entries.indexOf(fontSize)) { theme.setFontSize(FontSizeMode.entries[it]) }
                        })
                        ListItem(s.reduceMotion, icon = AppIcons.SLIDERS, subtitle = s.reduceMotionHint, showArrow = false, trailing = { AppSwitch(reduceMotion, theme::setReduceMotion) })
                    }
                }
                item(key = "general") {
                    CellGroup(s.general) {
                        ListItem(s.language, language?.nativeName ?: s.followSystem, icon = AppIcons.TRANSLATE, onClick = {
                            val options = listOf<AppLanguage?>(null) + AppLanguage.entries
                            choose(s.language, options.map { it?.nativeName ?: s.followSystem }, options.indexOf(language)) { graph.core.i18n.select(options[it]) }
                        })
                        ListItem(s.notifications, if (notify) s.notificationsOn else s.notificationsOff, icon = AppIcons.BELL, onClick = {
                            scope.launch {
                                // 系统的授权弹窗只有一次机会，弹不出来或想关闭时去系统设置
                                if (notify || graph.core.notifications.requestPermission() is AppResult.Failure) graph.core.system.openAppSettings()
                                notify = graph.core.notifications.isAllowed()
                            }
                        })
                        ListItem(s.systemPermissions, icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                        ListItem(s.clearCache, icon = AppIcons.DELETE, onClick = { graph.core.cache.clear(); overlay.toastSuccess(s.cleared) })
                        ListItem(s.version, if (update == UpdateState.UpToDate) graph.core.device.appVersion.ifEmpty { "-" } else s.newVersion(updateInfo.latest), icon = AppIcons.INFO, onClick = {
                            if (update == UpdateState.UpToDate) overlay.toast(s.upToDate) else scope.launch { showUpdate(graph, overlay, update) }
                        })
                    }
                }
                item(key = "privacy") {
                    CellGroup(s.privacy) {
                        Agreements.all.forEach { a ->
                            ListItem(a.title, icon = AppIcons.FILE, onClick = { Router.push(Pages.AGREEMENT, mapOf("id" to a.id, "view" to 1)) })
                        }
                        ListItem(s.revokePrivacy, icon = AppIcons.SHIELD, onClick = {
                            scope.launch {
                                if (overlay.confirm(s.revokeTitle, s.revokeMessage, confirmText = s.revoke, cancelText = ui.cancel, destructive = true)) {
                                    graph.agreements.revoke(Agreements.PRIVACY)
                                    Router.toMain()
                                }
                            }
                        })
                    }
                }
                if (session != null) item(key = "sign_out") {
                    AppButton(s.signOut, Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) {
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

    /** 主题色圆点，选中的带对勾 */
    @Composable
    private fun SkinDots() {
        val skin by graph.core.theme.skin.collectAsState()
        val selected = AppSkins.of(skin).id
        val dark = AppColors.isDark
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppSkins.all.forEach { item ->
                Box(
                    Modifier.pressable(scale = 0.9f) { graph.core.theme.setSkin(item.id) }.size(28.dp).clip(CircleShape).background(item.palette(dark).brand),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.id == selected) AppIcon(AppIcons.CHECK, size = AppDimens.iconS, tint = AppColors.textOnBrand)
                }
            }
        }
    }
}
