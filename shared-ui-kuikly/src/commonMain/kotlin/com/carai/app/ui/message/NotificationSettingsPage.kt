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
            AppTopBar("通知设置", topInset)
            if (!allowed) NoticeBar("系统通知已关闭，收不到任何推送。点这里打开", scroll = false, onClick = {
                scope.launch {
                    // 系统的授权弹窗只有一次机会，弹不出来时去系统设置
                    if (graph.core.notifications.requestPermission() is AppResult.Failure) graph.core.system.openAppSettings()
                    allowed = graph.core.notifications.isAllowed()
                }
            })
            LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 24).dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(key = "general") {
                    CellGroup(footer = "车辆安全告警不受这里的设置影响，始终会提醒你。") {
                        SwitchItem("接收推送通知", prefs.enabled, { on -> settings.update { it.copy(enabled = on) } }, description = "关闭后消息仍会进消息中心")
                        val mutedUntil = settings.mutedUntilText()
                        ListItem(
                            "临时静音", mutedUntil?.let { "到$it" } ?: "未开启", enabled = prefs.enabled,
                            onClick = {
                                scope.launch {
                                    val options = listOf<Pair<String, () -> Unit>>(
                                        "1 小时" to { settings.muteFor(HOUR) }, "3 小时" to { settings.muteFor(3 * HOUR) }, "8 小时" to { settings.muteFor(8 * HOUR) },
                                        "到早上 7:00" to { settings.muteUntilClock(7 * 60) },
                                    ) + if (mutedUntil != null) listOf("立即恢复" to { settings.muteFor(0) }) else emptyList()
                                    overlay.actionSheet(options.map { SheetAction(it.first) }, "这段时间不推送")?.let { options[it].second() }
                                }
                            },
                        )
                        SwitchItem("显示消息内容", prefs.showPreview, { on -> settings.update { it.copy(showPreview = on) } }, description = "关闭后只显示「你有一条新消息」", enabled = prefs.enabled)
                    }
                }
                item(key = "quiet") {
                    val q = prefs.quietHours
                    CellGroup("免打扰") {
                        SwitchItem("定时免打扰", q.enabled, { on -> settings.update { it.copy(quietHours = it.quietHours.copy(enabled = on)) } }, description = "这段时间只进消息中心，不响铃", enabled = prefs.enabled)
                        if (q.enabled && prefs.enabled) {
                            ListItem("开始时间", minuteText(q.startMinute), onClick = { editing = TimeField.START })
                            ListItem("结束时间", endMinuteText(q.startMinute, q.endMinute), onClick = { editing = TimeField.END })
                            ListItem("重复", q.days.title, subtitle = if (q.overnight && q.days != QuietDays.EVERY_DAY) "跨过零点时按开始那天算" else null, onClick = {
                                scope.launch {
                                    overlay.actionSheet(QuietDays.entries.map { SheetAction(it.title, selected = it == q.days) }, "在哪些天免打扰")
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
                    CellGroup("屏蔽的用户", footer = if (prefs.blockedSenders.isEmpty()) "在消息中心左滑消息，或在帖子、评论的「更多」里可以屏蔽用户。" else "他们的消息、帖子和评论都不会显示。") {
                        if (prefs.blockedSenders.isEmpty()) ListItem("没有屏蔽任何人", showArrow = false)
                        prefs.blockedSenders.forEach { s ->
                            ListItem(s.name, showArrow = false, leading = { Avatar(s.avatar, s.name, size = 32.dp) }, trailing = {
                                AppButton("解除", variant = ButtonVariant.Secondary, size = ButtonSize.Small) { settings.unblock(s.id) }
                            })
                        }
                    }
                }
                item(key = "system") {
                    CellGroup(footer = if (session == null) "登录后，这些设置会跟随你的账号。" else "设置已保存到账号，换手机后仍然有效。") {
                        ListItem("系统通知权限", if (allowed) "已开启" else "未开启", icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                    }
                }
            }
        }
        val q = prefs.quietHours
        TimePickerSheet(
            editing != null, minuteToTime(if (editing == TimeField.END) q.endMinute else q.startMinute), onDismiss = { editing = null },
            title = if (editing == TimeField.END) "结束时间" else "开始时间", minuteStep = 15,
        ) { t ->
            val minute = t.hour * 60 + t.minute
            val field = editing
            editing = null
            val next = if (field == TimeField.END) q.copy(endMinute = minute) else q.copy(startMinute = minute)
            if (next.startMinute == next.endMinute) overlay.toast("开始和结束时间不能相同") else settings.update { it.copy(quietHours = next) }
        }
    }
}

private fun modeText(prefs: NotificationPrefs, type: MessageType): String {
    val mode = prefs.modeOf(type)
    return when {
        type.locked -> "始终提醒"
        // 总开关关掉后其实不会推送，不能还写着「推送提醒」
        mode == ReceiveMode.NOTIFY && !prefs.enabled -> "推送已关闭"
        else -> mode.title
    }
}

private val ReceiveMode.hint: String
    get() = when (this) {
        ReceiveMode.NOTIFY -> "弹出通知，并显示未读红点"
        ReceiveMode.SILENT -> "不打扰，想看的时候再看"
        ReceiveMode.BLOCK -> "消息中心里也不出现"
    }

private const val HOUR = 3600_000L
