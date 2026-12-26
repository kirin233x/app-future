package com.carai.app.domain.contract

import kotlinx.coroutines.flow.Flow

/** 屏蔽了某个人（从哪里屏蔽都会发），已经打开的列表据此移除 TA 的内容 */
data class AuthorBlocked(val authorId: String)

/** 消息模块对外提供的能力：未读数、屏蔽名单、提醒开关。用 `graph.messageApi` */
interface MessageApi {
    /** 未读总数；设为「只进消息中心」的类型不算 */
    val unread: Flow<Int>
    val unreadNow: Int

    suspend fun refreshUnread()

    /** 屏蔽名单（用户 id）。名单和「通知设置 › 屏蔽的人」是同一份 */
    val blocked: Flow<Set<String>>

    /** 此刻的屏蔽名单 */
    val blockedNow: Set<String>

    fun block(user: Author)
    fun unblock(userId: String)

    /** 用户允不允许弹「用车提醒」通知 */
    val vehicleReminderEnabled: Flow<Boolean>
}
