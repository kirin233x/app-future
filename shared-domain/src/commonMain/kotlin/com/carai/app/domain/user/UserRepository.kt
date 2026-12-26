package com.carai.app.domain.user

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.session.User
import kotlinx.serialization.Serializable

/** 「我的」顶部资产 */
@Serializable
data class UserAssets(val points: Long = 0, val coupons: Int = 0, val orders: Int = 0)

/** 积分变动；[points] 为正是获得，为负是使用 */
@Serializable
data class PointRecord(val id: String, val title: String, val points: Long, val createdAtMillis: Long = 0)

/**
 * 签到进度，规则由服务端定：[rewards] 是一轮里每天的积分（一轮签满后从头开始），[streak] 是已连续签到的天数。
 * 「今天」按服务端的日期算，手机改时间不影响。
 */
@Serializable
data class CheckIn(val streak: Int = 0, val checkedToday: Boolean = false, val rewards: List<Long> = emptyList()) {
    /** 今天是这一轮的第几天，从 0 开始 */
    val todayIndex: Int get() = if (rewards.isEmpty()) 0 else (if (checkedToday) streak - 1 else streak).coerceAtLeast(0) % rewards.size
    val todayReward: Long get() = rewards.getOrElse(todayIndex) { 0 }
    /** 这一轮里第 [index] 天签过没有 */
    fun done(index: Int): Boolean = index < todayIndex || index == todayIndex && checkedToday
}

/** 只提交要改的字段，null 表示不改 */
@Serializable
data class UpdateProfileRequest(val nickname: String? = null, val avatar: String? = null)

interface UserRepository {
    /** 返回改完之后的资料 */
    suspend fun updateProfile(request: UpdateProfileRequest): AppResult<User>
    suspend fun assets(): AppResult<UserAssets>
    /** 积分明细，新的在前 */
    suspend fun pointRecords(cursor: String?, size: Int): AppResult<Page<PointRecord>>
    suspend fun checkInStatus(): AppResult<CheckIn>
    /** 签到，返回签完之后的进度。今天已经签过时返回业务错误 */
    suspend fun checkIn(): AppResult<CheckIn>
}

class RemoteUserRepository(private val http: HttpClient) : UserRepository {
    override suspend fun updateProfile(request: UpdateProfileRequest) = http.put<ApiEnvelope<User>>("/user/profile", jsonBody(request)).unwrap()
    override suspend fun assets() = http.get<ApiEnvelope<UserAssets>>("/user/assets").unwrap()
    override suspend fun pointRecords(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<PointRecord>>>("/user/points", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun checkInStatus() = http.get<ApiEnvelope<CheckIn>>("/user/check-in").unwrap()
    override suspend fun checkIn() = http.post<ApiEnvelope<CheckIn>>("/user/check-in").unwrap()
}

/** 改头像、昵称，成功后同步到登录态 */
class UpdateProfileUseCase(private val repo: UserRepository, private val sessions: SessionManager) {
    suspend operator fun invoke(nickname: String? = null, avatar: String? = null): AppResult<User> {
        val uid = sessions.current?.user?.id ?: return AppResult.Failure(AppError.Unauthorized())
        val name = nickname?.trim()
        name?.let(::nicknameError)?.let { return AppResult.Failure(AppError.Validation(it)) }
        return repo.updateProfile(UpdateProfileRequest(name, avatar)).map { saved ->
            // 等待期间可能换了账号；只同步这次改的字段（手机号等可能是脱敏后的）
            val now = sessions.current?.user?.takeIf { it.id == uid } ?: return@map saved
            now.copy(nickname = if (name != null) saved.nickname else now.nickname, avatar = if (avatar != null) saved.avatar else now.avatar).also(sessions::updateUser)
        }
    }

    companion object {
        const val MAX_NICKNAME = 16

        /** 不合格时的提示，合格时为 null */
        fun nicknameError(text: String): String? = when {
            text.isBlank() -> tr("昵称不能为空", "Nickname can't be empty")
            text.trim().length > MAX_NICKNAME -> tr("昵称最多 $MAX_NICKNAME 个字", "Up to $MAX_NICKNAME characters")
            else -> null
        }
    }
}
