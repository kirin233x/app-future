package com.carai.app.domain.user

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.api.PageDto
import kotlinx.serialization.Serializable

/** 「我的」顶部资产 */
@Serializable
data class UserAssets(val points: Long = 0, val coupons: Int = 0, val orders: Int = 0)

/** 积分变动；[points] 为正是获得，为负是使用 */
@Serializable
data class PointRecord(val id: String, val title: String, val points: Long, val createdAtMillis: Long = 0)

interface UserRepository {
    suspend fun assets(): AppResult<UserAssets>
    /** 积分明细，新的在前 */
    suspend fun pointRecords(cursor: String?, size: Int): AppResult<Page<PointRecord>>
}

class RemoteUserRepository(private val http: HttpClient) : UserRepository {
    override suspend fun assets() = http.get<ApiEnvelope<UserAssets>>("/user/assets").unwrap()
    override suspend fun pointRecords(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<PointRecord>>>("/user/points", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
}
