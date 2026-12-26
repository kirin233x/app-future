package com.carai.app.domain.message

import com.carai.app.domain.contract.Author
import com.carai.app.domain.contract.MessageApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 消息模块对外接口的实现 */
class MessageApiImpl(private val messages: MessageCenter, private val settings: NotificationSettings) : MessageApi {
    override val unread = messages.unread.map { it.values.sum() }.distinctUntilChanged()
    override val unreadNow get() = messages.unread.value.values.sum()
    override suspend fun refreshUnread() { messages.refreshUnread() }

    override val blocked = settings.prefs.map { it.blockedIds() }.distinctUntilChanged()
    override val blockedNow get() = settings.prefs.value.blockedIds()
    override fun block(user: Author) = settings.block(MessageSender(user.id, user.name, user.avatar))
    override fun unblock(userId: String) = settings.unblock(userId)

    override val vehicleReminderEnabled = settings.prefs.map { it.modeOf(MessageType.VEHICLE_REMINDER) != ReceiveMode.BLOCK }.distinctUntilChanged()

    private fun NotificationPrefs.blockedIds() = blockedSenders.map { it.id }.toSet()
}
