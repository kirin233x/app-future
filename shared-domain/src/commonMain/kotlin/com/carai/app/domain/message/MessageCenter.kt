package com.carai.app.domain.message

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.RequestOrder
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
import kotlinx.coroutines.flow.asStateFlow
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
    private val _unread = MutableStateFlow<Map<MessageType, Int>>(emptyMap())
    /** 各类型未读数；设为「只进消息中心」的不算，不显示红点 */
    val unread: StateFlow<Map<MessageType, Int>> = _unread.asStateFlow()

    private val order = RequestOrder()
    /** 最近收到的消息 id：推送可能重复 */
    private val received = ArrayDeque<String>()
    private var uid: String? = session.current?.user?.id

    init {
        session.addListener { s ->
            if (s?.user?.id != uid) {
                uid = s?.user?.id
                publish(emptyMap())
            }
        }
    }

    /** [fresh]：已经知道有变化（刚收到消息），不能用之前发出的请求。请求途中本地有改动时，这次的结果作废，保留本地的 */
    suspend fun refreshUnread(fresh: Boolean = false): AppResult<Int> {
        val owner = uid ?: return AppResult.Success(0)
        val ticket = order.start()
        return repo.unread(fresh).map { raw ->
            if (owner == uid && order.accept(UNREAD, ticket)) {
                show(raw.entries.groupBy({ MessageType.of(it.key) }, { it.value }).mapValues { it.value.sum() }.filterKeys(::countable))
            }
            _unread.value.values.sum()
        }
    }

    /** 一页消息；屏蔽的发送者和不接收的类型不返回（服务端也会过滤，这里保证刚改的设置立即生效） */
    suspend fun page(category: MessageCategory?, cursor: String?, size: Int): AppResult<Page<AppMessage>> =
        repo.list(category, cursor, size).map { p -> settings.prefs.value.let { prefs -> p.copy(items = p.items.filter(prefs::accepts)) } }

    suspend fun markRead(message: AppMessage): AppResult<Boolean> {
        if (message.read) return AppResult.Success(true)
        val owner = uid
        return repo.markRead(MarkReadRequest(ids = listOf(message.id))).onSuccess { if (owner == uid) reduce(message.kind) }
    }

    /** [category] 为 null 时全部标为已读 */
    suspend fun markAllRead(category: MessageCategory? = null): AppResult<Boolean> {
        val owner = uid
        return repo.markRead(MarkReadRequest(category = category?.id)).onSuccess {
            if (owner == uid) publish(if (category == null) emptyMap() else _unread.value.filterKeys { it.category != category })
        }
    }

    suspend fun delete(message: AppMessage): AppResult<Boolean> {
        val owner = uid
        return repo.delete(message.id).onSuccess { if (owner == uid && !message.read) reduce(message.kind) }
    }

    /** 按现在的设置，这条消息会怎么处理、为什么 */
    fun explain(message: AppMessage): DeliveryReason {
        val now = clock.now().toLocalDateTime(timeZone())
        return settings.prefs.value.explain(message, clock.nowMillis(), now.hour * 60 + now.minute, now.dayOfWeek.isoDayNumber)
    }

    /** 长连接收到消息：按用户的设置决定弹通知、只进列表还是丢弃 */
    fun receive(message: AppMessage): Delivery {
        if (message.id in received) return Delivery.DROP
        received.addLast(message.id)
        if (received.size > REMEMBERED) received.removeFirst()
        val prefs = settings.prefs.value
        val delivery = explain(message).delivery
        if (delivery == Delivery.DROP) return delivery
        if (countable(message.kind)) publish(_unread.value + (message.kind to (_unread.value[message.kind] ?: 0) + 1))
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

    private fun reduce(type: MessageType) = publish(_unread.value + (type to ((_unread.value[type] ?: 0) - 1).coerceAtLeast(0)))

    /** 本地的改动：之前发出的刷新不能再盖掉它 */
    private fun publish(value: Map<MessageType, Int>) {
        order.accept(UNREAD, order.start())
        show(value)
    }

    private fun show(value: Map<MessageType, Int>) {
        _unread.value = value.filterValues { it > 0 }
        notifications.setBadge(_unread.value.values.sum())
    }

    private companion object {
        const val UNREAD = "unread"
        const val REMEMBERED = 100
    }
}
