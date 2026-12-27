package com.carai.app.domain.message

import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupTask
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.contract.MessageApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 消息：消息中心、通知设置、屏蔽名单 */
class MessageGraph(private val ctx: ModuleContext) : ModuleGraph() {
    private val core = ctx.core

    /** 对外接口 */
    val api: MessageApi by lazy { MessageApiImpl(messages, notificationSettings) }

    val messageRepository: MessageRepository by lazy { RemoteMessageRepository(ctx.apiClient) }

    /** 通知偏好：每类消息怎么收、免打扰、屏蔽的发送者 */
    val notificationSettings by lazy { NotificationSettings(messageRepository, ctx.session, core.kv(KvIds.SETTINGS), core.offline, core.clock) { core.events.post(AuthorBlocked(it)) } }

    /** 未读数与实时消息 */
    val messages by lazy { MessageCenter(messageRepository, notificationSettings, ctx.session, core.notifications, core.events, core.clock) }

    override val skills get() = SenderSkill(messages, notificationSettings).let { listOf(MessageSkill(messages, notificationSettings, core.clock, core.notifications::isAllowed, it), it) }

    override val offlineHandlers get() = listOf(SyncPrefsHandler(messageRepository) { messages.refreshUnread() })

    override val startupTasks get() = listOf(
        StartupTask("message_unread", StartupStage.AFTER_PAGE, needsPrivacy = true) { scope -> scope.launch { refreshOnLogin() } },
    )

    /** 同一个账号重新登录也要拉：未读数跟着登录走，登录变了就清空 */
    private suspend fun refreshOnLogin() = ctx.session.state.map { it?.loginId }.distinctUntilChanged().filterNotNull().collect {
        notificationSettings.refresh()
        messages.refreshUnread()
    }
}
