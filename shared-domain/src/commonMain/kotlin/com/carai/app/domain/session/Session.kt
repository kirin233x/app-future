package com.carai.app.domain.session

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class User(
    val id: String,
    val nickname: String,
    val phone: String = "",
    val avatar: String = "",
)

/** 登录态。持久化在系统安全存储里（见 SessionStore），App 重启后自动恢复。 */
@Serializable
data class Session(
    val token: String,
    val refreshToken: String = "",
    /** [token] 的过期时间（epoch 毫秒），0 表示不过期 */
    val expiresAtMillis: Long = 0,
    val user: User,
    /** [refreshToken] 的过期时间，0 表示未知（用到失败为止） */
    val refreshExpiresAtMillis: Long = 0,
    /**
     * 第几次登录，由 [SessionManager] 分配，只在本次运行内有效。换新令牌、改资料不变；重新登录就变，哪怕是同一个账号。
     * 异步操作开始时记下它，结束时还一样才能写回结果，见 docs/ARCHITECTURE.md「线程模型」
     */
    @Transient val loginId: Long = 0,
) {
    /** 还能用 [refreshToken] 换新的 */
    fun canRefresh(nowMillis: Long): Boolean = refreshToken.isNotBlank() && refreshExpiresAtMillis !in 1..nowMillis

    /** 令牌已过期或即将过期，应先换新再发请求 */
    fun needsRefresh(nowMillis: Long, aheadMillis: Long = 60_000): Boolean =
        expiresAtMillis in 1..(nowMillis + aheadMillis) && canRefresh(nowMillis)

    /** 登录态彻底失效，需要重新登录 */
    fun isExpired(nowMillis: Long): Boolean = expiresAtMillis in 1..nowMillis && !canRefresh(nowMillis)
}
