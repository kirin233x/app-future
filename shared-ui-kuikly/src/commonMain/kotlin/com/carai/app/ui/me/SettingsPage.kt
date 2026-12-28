package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.i18n
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode
import com.carai.app.core.update.UpdateState
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.config.Flags
import com.carai.app.domain.verify.SensitiveAction
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.rememberVerify
import com.carai.app.ui.common.showUpdate
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppSkins
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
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
        val cloudAssistant by graph.settings.cloudAssistant.collectAsState()
        val fastVerify by graph.verifier.enabled.collectAsState(false)
        val verify = rememberVerify(graph)
        var notify by remember { mutableStateOf(false) }
        // 从系统设置返回后重新读取
        val foreground by graph.core.lifecycle.foreground.collectAsState()
        LaunchedEffect(foreground) { if (foreground) notify = graph.core.notifications.isAllowed() }

        /** 单选菜单，返回选中下标 */
        fun choose(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
            scope.launch {
                overlay.actionSheet(options.mapIndexed { i, text -> SheetAction(text, selected = i == selected) }, title)?.let(onSelect)
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("me_settings"), topInset)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "appearance") {
                    CellGroup(i18n("me_appearance")) {
                        SegmentedControl(ThemeMode.entries.map { it.title() }, ThemeMode.entries.indexOf(mode), Modifier.fillMaxWidth().padding(vertical = 12.dp)) { theme.setMode(ThemeMode.entries[it]) }
                        ListItem(i18n("me_accent_color"), icon = AppIcons.PALETTE, showArrow = false, trailing = { SkinDots() })
                        ListItem(i18n("me_text_size"), fontSize.title(), icon = AppIcons.TEXT, onClick = {
                            choose(i18n("me_text_size"), FontSizeMode.entries.map { it.title() }, FontSizeMode.entries.indexOf(fontSize)) { theme.setFontSize(FontSizeMode.entries[it]) }
                        })
                        ListItem(i18n("me_reduce_motion"), icon = AppIcons.SLIDERS, subtitle = i18n("me_reduce_motion_hint"), showArrow = false, trailing = { AppSwitch(reduceMotion, theme::setReduceMotion, label = i18n("me_reduce_motion")) })
                    }
                }
                item(key = "general") {
                    CellGroup(i18n("me_general")) {
                        ListItem(i18n("me_language"), language?.nativeName ?: i18n("me_follow_system"), icon = AppIcons.TRANSLATE, onClick = {
                            val options = listOf<AppLanguage?>(null) + AppLanguage.entries
                            choose(i18n("me_language"), options.map { it?.nativeName ?: i18n("me_follow_system") }, options.indexOf(language)) { graph.core.i18n.select(options[it]) }
                        })
                        ListItem(i18n("me_notifications"), if (notify) i18n("common_on") else i18n("common_off"), icon = AppIcons.BELL, onClick = { Router.push(Pages.NOTIFICATION_SETTINGS) })
                        // 没有配置大模型时，助手只用本机模型，这个开关没有意义
                        if (graph.config.llm.isValid) ListItem(i18n("me_cloud_assistant"), icon = AppIcons.SPARKLE, subtitle = i18n("me_cloud_assistant_hint"), showArrow = false, trailing = { AppSwitch(cloudAssistant, graph.settings::setCloudAssistant, label = i18n("me_cloud_assistant")) })
                        ListItem(i18n("me_system_permissions"), icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                        ListItem(i18n("me_storage"), icon = AppIcons.DATABASE, onClick = { Router.push(Pages.STORAGE) })
                        ListItem(i18n("me_version"), if (update == UpdateState.UpToDate) graph.core.device.appVersion.ifEmpty { "-" } else i18n("me_new_version", updateInfo.latest), icon = AppIcons.INFO, onClick = {
                            if (update == UpdateState.UpToDate) overlay.toast(i18n("me_up_to_date")) else scope.launch { showUpdate(graph, overlay, update) }
                        })
                    }
                }
                item(key = "privacy") {
                    CellGroup(i18n("me_terms_privacy")) {
                        Agreements.all.forEach { a ->
                            ListItem(a.title, icon = AppIcons.FILE, onClick = { Router.push(Pages.AGREEMENT, mapOf("id" to a.id, "view" to 1)) })
                        }
                        if (session != null) ListItem(i18n("me_fast_verify"), icon = AppIcons.FINGERPRINT, subtitle = i18n("me_fast_verify_hint"), showArrow = false, trailing = {
                            AppSwitch(fastVerify, label = i18n("me_fast_verify"), onCheckedChange = { on ->
                                scope.launch {
                                    if (on) verify(SensitiveAction.ENABLE_BIOMETRIC)
                                    else { graph.verifier.disable(); overlay.toast(i18n("me_fast_verify_off")) }
                                }
                            })
                        })
                        if (session != null) ListItem(i18n("me_delete_account"), icon = AppIcons.DELETE, onClick = { Router.push(Pages.DELETE_ACCOUNT) })
                        ListItem(i18n("me_withdraw_privacy_consent"), icon = AppIcons.SHIELD, onClick = {
                            scope.launch {
                                if (overlay.confirm(i18n("me_confirm_withdraw"), i18n("me_revoke_privacy_hint"), confirmText = i18n("me_withdraw"), cancelText = i18n("ui_cancel"), destructive = true)) {
                                    graph.agreements.revoke(Agreements.PRIVACY)
                                    Router.toMain()
                                }
                            }
                        })
                    }
                }
                if (session != null) item(key = "sign_out") {
                    AppButton(i18n("me_sign_out"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) {
                        scope.launch {
                            if (overlay.confirm(i18n("me_confirm_sign_out"), destructive = true, confirmText = i18n("me_sign_out"), cancelText = i18n("ui_cancel"))) {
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
                    Modifier.a11y(i18n(item.nameId), selected = item.id == selected).pressable(scale = 0.9f) { graph.core.theme.setSkin(item.id) }.size(28.dp).clip(CircleShape).background(item.palette(dark).brand),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.id == selected) AppIcon(AppIcons.CHECK, size = AppDimens.iconS, tint = AppColors.textOnBrand)
                }
            }
        }
    }
}
