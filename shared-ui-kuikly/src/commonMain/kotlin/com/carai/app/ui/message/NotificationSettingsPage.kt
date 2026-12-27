package com.carai.app.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.domain.message.MessageCategory
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.NotificationPrefs
import com.carai.app.domain.message.QuietDays
import com.carai.app.domain.message.ReceiveMode
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.endMinuteText
import com.carai.app.ui.common.minuteText
import com.carai.app.ui.common.minuteToTime
import com.carai.app.ui.common.rememberNow
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TimePickerSheet
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

private enum class TimeField { START, END }

/** 通知设置：总开关、临时静音、免打扰时段、每类消息的接收方式、屏蔽名单。改动立即生效，联网后同步到账号 */
@Page(Pages.NOTIFICATION_SETTINGS)
internal class NotificationSettingsPage : AppPage() {
    @Composable
    override fun Content() {
        val settings = graph.message.notificationSettings
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val prefs by settings.prefs.collectAsState()
        val session by graph.sessionManager.state.collectAsState()
        var allowed by remember { mutableStateOf(true) }
        var editing by remember { mutableStateOf<TimeField?>(null) }
        val foreground by graph.core.lifecycle.foreground.collectAsState()
        // 从系统设置返回后重新读取
        LaunchedEffect(foreground) { if (foreground) allowed = graph.core.notifications.isAllowed() }
        LaunchedEffect(session?.user?.id) { settings.refresh() }

        fun setMode(prefs: NotificationPrefs, type: MessageType) {
            scope.launch {
                val current = prefs.modeOf(type)
                overlay.actionSheet(ReceiveMode.entries.map { SheetAction(it.title, description = it.hint, selected = it == current) }, type.title)
                    ?.let { settings.setMode(listOf(type), ReceiveMode.entries[it]) }
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("message_notification_settings"), topInset)
            if (!allowed) NoticeBar(i18n("message_system_notifications_off"), scroll = false, onClick = {
                scope.launch {
                    // 系统的授权弹窗只有一次机会，弹不出来时去系统设置
                    if (graph.core.notifications.requestPermission() is AppResult.Failure) graph.core.system.openAppSettings()
                    allowed = graph.core.notifications.isAllowed()
                }
            })
            LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 24).dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(key = "general") {
                    CellGroup(footer = i18n("message_security_always_on")) {
                        SwitchItem(i18n("message_push_notifications"), prefs.enabled, { on -> settings.update { it.copy(enabled = on) } }, description = i18n("message_push_hint"))
                        val now = rememberNow(graph)
                        val mutedUntil = remember(prefs, now) { settings.mutedUntilText() }
                        ListItem(
                            i18n("message_mute_for_now"), mutedUntil?.let { i18n("message_until", it) } ?: i18n("common_off"), enabled = prefs.enabled,
                            onClick = {
                                scope.launch {
                                    val options = listOf<Pair<String, () -> Unit>>(
                                        i18n("message_one_hour") to { settings.muteFor(HOUR) }, i18n("message_three_hours") to { settings.muteFor(3 * HOUR) }, i18n("message_eight_hours") to { settings.muteFor(8 * HOUR) },
                                        i18n("message_until_morning") to { settings.muteUntilClock(7 * 60) },
                                    ) + if (mutedUntil != null) listOf(i18n("message_resume_now") to { settings.muteFor(0) }) else emptyList()
                                    overlay.actionSheet(options.map { SheetAction(it.first) }, i18n("message_mute_hint"))?.let { options[it].second() }
                                }
                            },
                        )
                        SwitchItem(i18n("message_show_message_content"), prefs.showPreview, { on -> settings.update { it.copy(showPreview = on) } }, description = i18n("message_show_content_hint"), enabled = prefs.enabled)
                    }
                }
                item(key = "quiet") {
                    val q = prefs.quietHours
                    CellGroup(i18n("message_do_not_disturb")) {
                        SwitchItem(i18n("message_scheduled_do_not_disturb"), q.enabled, { on -> settings.update { it.copy(quietHours = it.quietHours.copy(enabled = on)) } }, description = i18n("message_quiet_hours_hint"), enabled = prefs.enabled)
                        if (q.enabled && prefs.enabled) {
                            ListItem(i18n("common_start_time"), minuteText(q.startMinute), onClick = { editing = TimeField.START })
                            ListItem(i18n("common_end_time"), endMinuteText(q.startMinute, q.endMinute), onClick = { editing = TimeField.END })
                            ListItem(i18n("message_repeat"), q.days.title, subtitle = if (q.overnight && q.days != QuietDays.EVERY_DAY) i18n("message_overnight_hint") else null, onClick = {
                                scope.launch {
                                    overlay.actionSheet(QuietDays.entries.map { SheetAction(it.title, selected = it == q.days) }, i18n("message_which_days"))
                                        ?.let { i -> settings.update { it.copy(quietHours = it.quietHours.copy(days = QuietDays.entries[i])) } }
                                }
                            })
                        }
                    }
                }
                MessageCategory.entries.forEach { category ->
                    item(key = category.id) {
                        CellGroup(category.title) {
                            category.types.forEach { type ->
                                ListItem(
                                    type.title, modeText(prefs, type), showArrow = !type.locked, icon = type.icon, subtitle = type.hint,
                                    onClick = if (type.locked) null else ({ setMode(prefs, type) }),
                                )
                            }
                        }
                    }
                }
                item(key = "blocked") {
                    CellGroup(i18n("message_blocked_users"), footer = if (prefs.blockedSenders.isEmpty()) i18n("message_block_hint") else i18n("message_blocked_hint")) {
                        if (prefs.blockedSenders.isEmpty()) ListItem(i18n("message_none_blocked"), showArrow = false)
                        prefs.blockedSenders.forEach { s ->
                            ListItem(s.name, showArrow = false, leading = { Avatar(s.avatar, s.name, size = 32.dp) }, trailing = {
                                AppButton(i18n("message_unblock"), variant = ButtonVariant.Secondary, size = ButtonSize.Small) { settings.unblock(s.id) }
                            })
                        }
                    }
                }
                item(key = "system") {
                    CellGroup(footer = if (session == null) i18n("message_login_to_sync") else i18n("message_synced_to_account")) {
                        ListItem(i18n("message_system_notification_permission"), if (allowed) i18n("common_on") else i18n("common_off"), icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                    }
                }
            }
        }
        val q = prefs.quietHours
        TimePickerSheet(
            editing != null, minuteToTime(if (editing == TimeField.END) q.endMinute else q.startMinute), onDismiss = { editing = null },
            title = if (editing == TimeField.END) i18n("common_end_time") else i18n("common_start_time"), minuteStep = 15,
        ) { t ->
            val minute = t.hour * 60 + t.minute
            val field = editing
            editing = null
            val next = if (field == TimeField.END) q.copy(endMinute = minute) else q.copy(startMinute = minute)
            if (next.startMinute == next.endMinute) overlay.toast(i18n("message_same_start_and_end")) else settings.update { it.copy(quietHours = next) }
        }
    }
}

private fun modeText(prefs: NotificationPrefs, type: MessageType): String {
    val mode = prefs.modeOf(type)
    return when {
        type.locked -> i18n("message_always_on")
        // 总开关关掉后其实不会推送，不能还写着「推送提醒」
        mode == ReceiveMode.NOTIFY && !prefs.enabled -> i18n("message_push_is_off")
        else -> mode.title
    }
}

private val ReceiveMode.hint: String
    get() = when (this) {
        ReceiveMode.NOTIFY -> i18n("message_notify_hint")
        ReceiveMode.SILENT -> i18n("message_silent_hint")
        ReceiveMode.BLOCK -> i18n("message_also_hidden_from_messages")
    }

private const val HOUR = 3600_000L
