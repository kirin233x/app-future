package com.carai.app.domain.user

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

/** 「我的」顶部资产 */
@Serializable
data class UserAssets(val points: Long = 0, val coupons: Int = 0, val orders: Int = 0, val unreadMessages: Int = 0)

interface UserRepository {
    suspend fun assets(): AppResult<UserAssets>
}

class RemoteUserRepository(private val http: HttpClient) : UserRepository {
    override suspend fun assets() = http.get<ApiEnvelope<UserAssets>>("/user/assets").unwrap()
}
