package com.carai.app.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppResult
import com.carai.app.domain.message.MessageCategory
import com.carai.app.domain.message.NotificationPrefs
import com.carai.app.domain.message.QuietDays
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.ReceiveMode
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.CommonTexts
import com.carai.app.ui.common.endMinuteText
import com.carai.app.ui.common.minuteText
import com.carai.app.ui.common.minuteToTime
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
            AppTopBar(MessageTexts.notificationSettings, topInset)
            if (!allowed) NoticeBar(MessageTexts.systemNotificationsOff, scroll = false, onClick = {
                scope.launch {
                    // 系统的授权弹窗只有一次机会，弹不出来时去系统设置
                    if (graph.core.notifications.requestPermission() is AppResult.Failure) graph.core.system.openAppSettings()
                    allowed = graph.core.notifications.isAllowed()
                }
            })
            LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 24).dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(key = "general") {
                    CellGroup(footer = MessageTexts.securityAlwaysOn) {
                        SwitchItem(MessageTexts.pushNotifications, prefs.enabled, { on -> settings.update { it.copy(enabled = on) } }, description = MessageTexts.pushHint)
                        val mutedUntil = settings.mutedUntilText()
                        ListItem(
                            MessageTexts.muteForNow, mutedUntil?.let { MessageTexts.until(it) } ?: CommonTexts.off, enabled = prefs.enabled,
                            onClick = {
                                scope.launch {
                                    val options = listOf<Pair<String, () -> Unit>>(
                                        MessageTexts.oneHour to { settings.muteFor(HOUR) }, MessageTexts.threeHours to { settings.muteFor(3 * HOUR) }, MessageTexts.eightHours to { settings.muteFor(8 * HOUR) },
                                        MessageTexts.untilMorning to { settings.muteUntilClock(7 * 60) },
                                    ) + if (mutedUntil != null) listOf(MessageTexts.resumeNow to { settings.muteFor(0) }) else emptyList()
                                    overlay.actionSheet(options.map { SheetAction(it.first) }, MessageTexts.muteHint)?.let { options[it].second() }
                                }
                            },
                        )
                        SwitchItem(MessageTexts.showMessageContent, prefs.showPreview, { on -> settings.update { it.copy(showPreview = on) } }, description = MessageTexts.showContentHint, enabled = prefs.enabled)
                    }
                }
                item(key = "quiet") {
                    val q = prefs.quietHours
                    CellGroup(MessageTexts.doNotDisturb) {
                        SwitchItem(MessageTexts.scheduledDoNotDisturb, q.enabled, { on -> settings.update { it.copy(quietHours = it.quietHours.copy(enabled = on)) } }, description = MessageTexts.quietHoursHint, enabled = prefs.enabled)
                        if (q.enabled && prefs.enabled) {
                            ListItem(CommonTexts.startTime, minuteText(q.startMinute), onClick = { editing = TimeField.START })
                            ListItem(CommonTexts.endTime, endMinuteText(q.startMinute, q.endMinute), onClick = { editing = TimeField.END })
                            ListItem(MessageTexts.repeat, q.days.title, subtitle = if (q.overnight && q.days != QuietDays.EVERY_DAY) MessageTexts.overnightHint else null, onClick = {
                                scope.launch {
                                    overlay.actionSheet(QuietDays.entries.map { SheetAction(it.title, selected = it == q.days) }, MessageTexts.whichDays)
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
                    CellGroup(MessageTexts.blockedUsers, footer = if (prefs.blockedSenders.isEmpty()) MessageTexts.blockHint else MessageTexts.blockedHint) {
                        if (prefs.blockedSenders.isEmpty()) ListItem(MessageTexts.noneBlocked, showArrow = false)
                        prefs.blockedSenders.forEach { s ->
                            ListItem(s.name, showArrow = false, leading = { Avatar(s.avatar, s.name, size = 32.dp) }, trailing = {
                                AppButton(MessageTexts.unblock, variant = ButtonVariant.Secondary, size = ButtonSize.Small) { settings.unblock(s.id) }
                            })
                        }
                    }
                }
                item(key = "system") {
                    CellGroup(footer = if (session == null) MessageTexts.loginToSync else MessageTexts.syncedToAccount) {
                        ListItem(MessageTexts.systemNotificationPermission, if (allowed) CommonTexts.on else CommonTexts.off, icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                    }
                }
            }
        }
        val q = prefs.quietHours
        TimePickerSheet(
            editing != null, minuteToTime(if (editing == TimeField.END) q.endMinute else q.startMinute), onDismiss = { editing = null },
            title = if (editing == TimeField.END) CommonTexts.endTime else CommonTexts.startTime, minuteStep = 15,
        ) { t ->
            val minute = t.hour * 60 + t.minute
            val field = editing
            editing = null
            val next = if (field == TimeField.END) q.copy(endMinute = minute) else q.copy(startMinute = minute)
            if (next.startMinute == next.endMinute) overlay.toast(MessageTexts.sameStartAndEnd) else settings.update { it.copy(quietHours = next) }
        }
    }
}

private fun modeText(prefs: NotificationPrefs, type: MessageType): String {
    val mode = prefs.modeOf(type)
    return when {
        type.locked -> MessageTexts.alwaysOn
        // 总开关关掉后其实不会推送，不能还写着「推送提醒」
        mode == ReceiveMode.NOTIFY && !prefs.enabled -> MessageTexts.pushIsOff
        else -> mode.title
    }
}

private val ReceiveMode.hint: String
    get() = when (this) {
        ReceiveMode.NOTIFY -> MessageTexts.notifyHint
        ReceiveMode.SILENT -> MessageTexts.silentHint
        ReceiveMode.BLOCK -> MessageTexts.alsoHiddenFromMessages
    }

private const val HOUR = 3600_000L
