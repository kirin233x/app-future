package com.carai.app.domain.message

import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.OrderedState
import com.carai.app.core.offline.OfflineHandler
import com.carai.app.core.offline.OfflineQueue
import com.carai.app.core.offline.OfflineTask
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.toLocalDateTime

/**
 * 通知偏好的单一数据源。改动立即生效并写本地，再经离线队列提交到服务端：断网时改的，联网后自动补上。
 * 未登录时只存在本机；登录后以服务端为准。
 */
class NotificationSettings(
    private val repo: MessageRepository,
    private val session: SessionManager,
    private val kv: KeyValueStore,
    private val offline: OfflineQueue,
    private val clock: AppClock,
    /** 新屏蔽了一个人（参数是 TA 的 id），不管是从帖子、消息中心还是助手屏蔽的 */
    private val onBlocked: (senderId: String) -> Unit = {},
) {
    /** 偏好和它属于谁放在一起换：写存储时用的一定是同一个人的位置 */
    private data class State(val uid: String?, val prefs: NotificationPrefs)

    private val data = OrderedState(load(session.current?.user?.id))
    val prefs: StateFlow<NotificationPrefs> = data.view { it.prefs }

    init {
        session.addListener { s -> data.update { if (s?.user?.id == it.uid) it else load(s?.user?.id) } }
    }

    /** 从服务端拉取；本机有还没提交的改动时跳过，避免把用户刚改的盖掉 */
    suspend fun refresh(): AppResult<NotificationPrefs> {
        val owner = data.value.uid ?: return AppResult.Success(prefs.value)
        val ticket = data.start()
        if (offline.hasPending(SyncPrefsHandler.MERGE_KEY)) return AppResult.Success(prefs.value)
        return repo.prefs().onSuccess { new ->
            if (data.commit(PREFS, ticket) { s -> s.copy(prefs = new).takeIf { s.uid == owner && !offline.hasPending(SyncPrefsHandler.MERGE_KEY) } }) save(owner)
        }
    }

    fun update(change: (NotificationPrefs) -> NotificationPrefs) {
        if (!data.edit(PREFS) { s -> change(s.prefs).takeIf { it != s.prefs }?.let { s.copy(prefs = it) } }) return
        val now = data.value
        save(now.uid)
        if (now.uid != null) offline.enqueue(SyncPrefsHandler.TYPE, now.prefs, NotificationPrefs.serializer(), SyncPrefsHandler.MERGE_KEY)
    }

    /** 改设置并返回「撤销」；撤销时如果设置又被改过就不动，返回 false */
    fun undoable(edit: NotificationSettings.() -> Unit): () -> Boolean {
        val old = prefs.value
        edit()
        val new = prefs.value
        return { (prefs.value == new).also { if (it) update { old } } }
    }

    fun setMode(types: Collection<MessageType>, mode: ReceiveMode) = update { it.withMode(types, mode) }

    fun block(sender: MessageSender) {
        if (prefs.value.isBlocked(sender.id)) return
        update { it.copy(blockedSenders = it.blockedSenders + sender) }
        onBlocked(sender.id)
    }

    fun unblock(senderId: String) = update { p -> p.copy(blockedSenders = p.blockedSenders.filterNot { it.id == senderId }) }

    /** 临时静音一段时间；0 = 立即恢复 */
    fun muteFor(millis: Long) = update { it.copy(mutedUntil = if (millis <= 0) 0 else clock.nowMillis() + millis) }

    /** 临时静音 [minutes] 分钟后的整分，如 22:30:40 说「到七点」，就在 07:00:00 恢复 */
    fun muteForWholeMinutes(minutes: Int) = update { it.copy(mutedUntil = (clock.nowMillis() / 60_000 + minutes) * 60_000) }

    /** 临时静音到下一个钟点，[minuteOfDay] = 一天中的第几分钟 */
    fun muteUntilClock(minuteOfDay: Int) {
        val now = DateTimes.fromMillis(clock.nowMillis()).toLocalDateTime(DateTimes.timeZone())
        val wait = (minuteOfDay - now.hour * 60 - now.minute + DAY_MINUTES) % DAY_MINUTES
        muteForWholeMinutes(if (wait == 0) DAY_MINUTES else wait)
    }

    /** 临时静音到什么时候，如「明天 07:00」；没有静音时为 null */
    fun mutedUntilText(): String? {
        val until = prefs.value.mutedUntil
        if (until <= clock.nowMillis()) return null
        val today = DateTimes.isSameDay(DateTimes.fromMillis(clock.nowMillis()), DateTimes.fromMillis(until))
        return (if (today) i18n("message_today_prefix") else i18n("message_tomorrow_prefix")) + DateTimes.formatMillis(until, "HH:mm")
    }

    private fun save(uid: String?) = data.settled({ s -> s.prefs.takeIf { s.uid == uid } }) { kv.putObject(key(uid), it) }

    private fun load(uid: String?) = State(uid, kv.getObject<NotificationPrefs>(key(uid)) ?: NotificationPrefs())

    private fun key(uid: String?) = "notify.prefs.${uid ?: "guest"}"

    private companion object {
        const val PREFS = "prefs"
        const val DAY_MINUTES = 24 * 60
    }
}

/** 把最新一次的偏好提交到服务端；相同 mergeKey 只保留最后一次。[onSaved]：未读数由服务端按偏好统计，提交后要重新取 */
class SyncPrefsHandler(private val repo: MessageRepository, private val onSaved: suspend () -> Unit) : OfflineHandler<NotificationPrefs>(TYPE, NotificationPrefs.serializer()) {
    override suspend fun execute(payload: NotificationPrefs, task: OfflineTask): AppResult<*> = repo.savePrefs(payload).also { if (it is AppResult.Success) onSaved() }

    companion object {
        const val TYPE = "notify.prefs"
        const val MERGE_KEY = "notify.prefs"
    }
}
