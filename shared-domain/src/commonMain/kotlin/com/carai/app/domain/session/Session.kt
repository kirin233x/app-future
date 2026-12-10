package com.carai.app.domain.session

import kotlinx.serialization.Serializable

@Serializable
data class User(
    val id: String,
    val nickname: String,
    val phone: String = "",
    val avatar: String = "",
)

/** 登录态。持久化在 MMKV（KvIds.SESSION）里，App 重启后自动恢复。 */
@Serializable
data class Session(
    val token: String,
    val refreshToken: String = "",
    /** 过期时间（epoch 毫秒），0 表示不过期 */
    val expiresAtMillis: Long = 0,
    val user: User,
) {
    fun isExpired(nowMillis: Long): Boolean = expiresAtMillis in 1..nowMillis
}
