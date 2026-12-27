package com.carai.app.domain.message

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.OrderedState
import com.carai.app.core.notify.LocalNotification
import com.carai.app.core.notify.Notifications
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime

/** 收到一条新消息（长连接），消息列表据此插到最前面 */
data class MessageReceived(val message: AppMessage)

/** 消息的未读数与实时到达。列表内容由页面分页加载，不在这里另存一份 */
class MessageCenter(
    private val repo: MessageRepository,
    private val settings: NotificationSettings,
    private val session: SessionManager,
    private val notifications: Notifications,
    private val events: EventBus,
    private val clock: AppClock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** [login] 是第几次登录：之前登录发起的操作晚到时对不上，不会改到现在的 */
    private data class State(val login: Long?, val unread: Map<MessageType, Int> = emptyMap())

    private val data = OrderedState(State(session.loginId))
    /** 各类型未读数；设为「只进消息中心」的不算，不显示红点 */
    val unread: StateFlow<Map<MessageType, Int>> = data.view { it.unread }

    /** 最近收到的消息 id：推送可能重复 */
    private val received = MutableStateFlow(emptyList<String>())

    init {
        session.addListener { s ->
            if (s?.loginId != data.value.login) {
                data.update { State(s?.loginId) }
                showBadge()
            }
        }
    }

    /** [fresh]：已经知道有变化（刚收到消息），不能用之前发出的请求。请求途中本地有改动时，这次的结果作废，保留本地的 */
    suspend fun refreshUnread(fresh: Boolean = false): AppResult<Int> {
        val login = session.loginId ?: return AppResult.Success(0)
        val ticket = data.start()
        return repo.unread(fresh).map { raw ->
            val counts = raw.entries.groupBy({ MessageType.of(it.key) }, { it.value }).mapValues { it.value.sum() }.filterKeys(::countable)
            if (data.commit(UNREAD, ticket) { it.with(login) { counts } }) showBadge()
            unread.value.values.sum()
        }
    }

    /** 一页消息；屏蔽的发送者和不接收的类型不返回（服务端也会过滤，这里保证刚改的设置立即生效） */
    suspend fun page(category: MessageCategory?, cursor: String?, size: Int): AppResult<Page<AppMessage>> =
        repo.list(category, cursor, size).map { p -> settings.prefs.value.let { prefs -> p.copy(items = p.items.filter(prefs::accepts)) } }

    suspend fun markRead(message: AppMessage): AppResult<Boolean> {
        if (message.read) return AppResult.Success(true)
        val login = session.loginId
        return repo.markRead(MarkReadRequest(ids = listOf(message.id))).onSuccess { reduce(login, message.kind) }
    }

    /** [category] 为 null 时全部标为已读 */
    suspend fun markAllRead(category: MessageCategory? = null): AppResult<Boolean> {
        val login = session.loginId
        return repo.markRead(MarkReadRequest(category = category?.id)).onSuccess {
            change(login) { now -> if (category == null) emptyMap() else now.filterKeys { it.category != category } }
        }
    }

    suspend fun delete(message: AppMessage): AppResult<Boolean> {
        val login = session.loginId
        return repo.delete(message.id).onSuccess { if (!message.read) reduce(login, message.kind) }
    }

    /** 按现在的设置，这条消息会怎么处理、为什么 */
    fun explain(message: AppMessage): DeliveryReason {
        val now = clock.now().toLocalDateTime(timeZone())
        return settings.prefs.value.explain(message, clock.nowMillis(), now.hour * 60 + now.minute, now.dayOfWeek.isoDayNumber)
    }

    /** 长连接收到消息：按用户的设置决定弹通知、只进列表还是丢弃 */
    fun receive(message: AppMessage): Delivery {
        val known = received.getAndUpdate { if (message.id in it) it else (it + message.id).takeLast(REMEMBERED) }
        if (message.id in known) return Delivery.DROP
        val prefs = settings.prefs.value
        val delivery = explain(message).delivery
        if (delivery == Delivery.DROP) return delivery
        if (countable(message.kind)) change(session.loginId) { it + (message.kind to (it[message.kind] ?: 0) + 1) }
        events.post(MessageReceived(message))
        if (delivery == Delivery.ALERT) {
            val hidden = !prefs.showPreview && !message.kind.locked
            notifications.show(
                LocalNotification(
                    "msg-${message.id}", if (hidden) message.kind.title else message.title, if (hidden) i18n("message_hidden_content") else message.content,
                    message.kind.channel, message.link.ifEmpty { null },
                ),
            )
        }
        return delivery
    }

    private fun countable(type: MessageType) = settings.prefs.value.modeOf(type) == ReceiveMode.NOTIFY

    private fun reduce(login: Long?, type: MessageType) = change(login) { it + (type to (it[type] ?: 0) - 1) }

    /** 本地的改动：之前发出的刷新不能再盖掉它 */
    private fun change(login: Long?, counts: (Map<MessageType, Int>) -> Map<MessageType, Int>) {
        if (data.edit(UNREAD) { it.with(login, counts) }) showBadge()
    }

    private fun State.with(login: Long?, counts: (Map<MessageType, Int>) -> Map<MessageType, Int>): State? =
        if (login == this.login) copy(unread = counts(unread).filterValues { it > 0 }) else null

    private fun showBadge() = data.settled({ it.unread.values.sum() }, notifications::setBadge)

    private companion object {
        const val UNREAD = "unread"
        const val REMEMBERED = 100
    }
}
