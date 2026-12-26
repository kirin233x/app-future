package com.carai.app.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.message.AppMessage
import com.carai.app.domain.message.MessageCategory
import com.carai.app.domain.message.MessageReceived
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.NotificationSettings
import com.carai.app.domain.message.ReceiveMode
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.BadgedBox
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.SwipeAction
import com.carai.app.uikit.components.SwipeActionItem
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.rememberSwipeActionGroup
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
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
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 消息中心：按大类分 Tab；左滑删除、调整这类消息的接收方式或屏蔽发送者。参数 category 指定初始 Tab */
@Page(Pages.MESSAGE_CENTER)
internal class MessageCenterPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val openLink = rememberLinkOpener(WebScenes.MESSAGE.id)
        val unread by graph.message.messages.unread.collectAsState()
        val prefs by graph.message.notificationSettings.prefs.collectAsState()
        val tabs = remember { listOf<MessageCategory?>(null) + MessageCategory.entries }
        val lists = remember { tabs.map { c -> Paginator<AppMessage>(scope, keyOf = { it.id }) { cursor, size -> graph.message.messages.page(c, cursor, size) } } }

        LaunchedEffect(Unit) { graph.message.messages.refreshUnread() }
        LaunchedEffect(Unit) {
            graph.core.events.events<MessageReceived>().collect { e ->
                lists.forEachIndexed { i, l -> if ((tabs[i] == null || tabs[i] == e.message.kind.category) && l.state.value.loaded) l.update { old -> listOf(e.message) + old.filterNot { it.id == e.message.id } } }
            }
        }
        // 改了接收方式或屏蔽名单，已经加载的内容立即按新规则过滤
        LaunchedEffect(prefs) { lists.forEach { l -> l.update { old -> old.filter(prefs::accepts) } } }

        fun change(message: AppMessage, transform: (List<AppMessage>) -> List<AppMessage>) = lists.forEach { l -> if (l.state.value.items.any { it.id == message.id }) l.update(transform) }

        fun open(m: AppMessage) {
            if (!m.read) {
                change(m) { l -> l.map { if (it.id == m.id) it.copy(read = true) else it } }
                scope.launch { graph.message.messages.markRead(m) }
            }
            if (m.link.isNotEmpty()) openLink(m.link)
        }

        /** 改通知设置，不再接收的消息会马上从列表消失，所以要能撤销 */
        fun adjust(edit: NotificationSettings.() -> Unit) {
            val before = lists.map { it.state.value.items }
            val undo = graph.message.notificationSettings.undoable(edit)
            overlay.showSnackbar(tr("已设置，可在通知设置里修改", "Done. You can change this in notification settings."), tr("撤销", "Undo"), bottomOffset = bottomInset.dp) {
                if (!undo()) return@showSnackbar overlay.toast(tr("设置又改过了，请到通知设置里调整", "Settings have changed since. Please adjust them in notification settings."))
                lists.forEachIndexed { i, l -> l.update { now -> (now + before[i]).distinctBy { it.id }.sortedByDescending { it.createdAtMillis } } }
            }
        }

        fun more(m: AppMessage) {
            val type = m.kind
            val sender = m.sender
            scope.launch {
                val options = buildList {
                    if (!type.locked) {
                        add(SheetAction(tr("「${type.title}」只进消息中心", "Deliver “${type.title}” quietly"), icon = AppIcons.BELL, description = tr("不推送，也没有红点", "No push and no badge")) to { adjust { setMode(listOf(type), ReceiveMode.SILENT) } })
                        add(SheetAction(tr("不再接收「${type.title}」", "Stop receiving “${type.title}”"), icon = AppIcons.MUTE) to { adjust { setMode(listOf(type), ReceiveMode.BLOCK) } })
                    }
                    if (sender != null) add(SheetAction(tr("屏蔽 ${sender.name}", "Block ${sender.name}"), icon = AppIcons.EYE_OFF, destructive = true) to { adjust { block(sender) } })
                    add(SheetAction(tr("通知设置", "Notification settings"), icon = AppIcons.SETTINGS) to { Router.push(Pages.NOTIFICATION_SETTINGS); Unit })
                }
                val i = overlay.actionSheet(options.map { it.first }, type.title) ?: return@launch
                options[i].second()
            }
        }

        fun delete(m: AppMessage) {
            scope.launch { graph.message.messages.delete(m).onSuccess { change(m) { l -> l.filterNot { it.id == m.id } } }.onFailure { overlay.toast(it.userMessage) } }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(
                tr("消息中心", "Messages"), topInset,
                actions = listOf(
                    TopBarAction(tr("全部已读", "Mark all as read"), AppIcons.CHECK) {
                        // 「只进消息中心」的类型不计入 unread，但列表里仍有未读标记
                        if (unread.isEmpty() && lists.none { l -> l.state.value.items.any { !it.read } }) overlay.toast(tr("没有未读消息", "No unread messages"))
                        else scope.launch {
                            graph.message.messages.markAllRead().onSuccess { lists.forEach { l -> l.update { old -> old.map { it.copy(read = true) } } } }.onFailure { overlay.toast(it.userMessage) }
                        }
                    },
                    TopBarAction(tr("通知设置", "Notification settings"), AppIcons.SETTINGS) { Router.push(Pages.NOTIFICATION_SETTINGS) },
                ),
            )
            val badges = tabs.mapIndexedNotNull { i, c -> c?.let { unread.filterKeys { t -> t.category == c }.values.sum() }?.let(Formats::badge)?.let { i to it } }.toMap()
            val initial = remember { tabs.indexOfFirst { it?.id == params.optString("category") }.coerceAtLeast(0) }
            TabPager(tabs.map { it?.title ?: tr("全部", "All") }, Modifier.weight(1f), scrollableTabs = true, state = rememberPagerState(initial) { tabs.size }, badges = badges) { index ->
                val list = lists[index]
                val swipe = rememberSwipeActionGroup()
                LaunchedEffect(list) { if (!list.state.value.loaded) list.refresh() }
                PagingList(list, key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 10.dp, emptyText = tr("暂时没有消息", "No messages")) { m ->
                    Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusCard))) {
                        SwipeAction(
                            m.id, swipe,
                            listOf(SwipeActionItem(tr("更多", "More"), AppColors.warning) { more(m) }, SwipeActionItem(tr("删除", "Delete"), AppColors.danger) { delete(m) }),
                        ) { MessageRow(m, DateTimes.relative(DateTimes.fromMillis(m.createdAtMillis), graph.clock.now())) { open(m) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRow(m: AppMessage, time: String, onClick: () -> Unit) {
    Row(Modifier.pressable(onClick = onClick).fillMaxWidth().background(AppColors.cardBg).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BadgedBox(if (m.read) null else "") {
            val sender = m.sender
            if (sender != null) Avatar(sender.avatar, sender.name, size = 40.dp)
            else {
                val color = if (m.kind.locked) AppColors.danger else AppColors.brand
                Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { AppIcon(m.kind.icon, size = AppDimens.iconM, tint = color) }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, fontWeight = if (m.read) FontWeight.Normal else FontWeight.SemiBold),
                )
                Text(time, Modifier.padding(start = 8.dp), maxLines = 1, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textHint))
            }
            Text(m.content, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary, lineHeight = 19.sp * AppFonts.scale))
        }
    }
}

internal val MessageType.icon: IconData
    get() = when (this) {
        MessageType.VEHICLE_ALERT -> AppIcons.WARNING
        MessageType.VEHICLE_REMINDER -> AppIcons.CAR
        MessageType.LIKE -> AppIcons.HEART
        MessageType.COMMENT -> AppIcons.COMMENT
        MessageType.FOLLOW -> AppIcons.USERS
        MessageType.BOOKING -> AppIcons.CALENDAR
        MessageType.ORDER -> AppIcons.ORDER
        MessageType.SYSTEM -> AppIcons.BELL
        MessageType.MARKETING -> AppIcons.GIFT
    }
