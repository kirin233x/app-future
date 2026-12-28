package com.carai.app.domain.community

import com.carai.app.domain.contract.ReportTarget
import com.carai.app.domain.contract.ReportReason
import com.carai.app.domain.contract.CommunityApi
import com.carai.app.domain.contract.Author
import com.carai.app.core.event.EventBus
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.session.SessionManager
import kotlinx.serialization.Serializable

/** 作者主页的信息 */
@Serializable
data class AuthorProfile(val author: Author, val bio: String = "", val followers: Int = 0, val following: Int = 0, val posts: Int = 0, val followed: Boolean = false)

@Serializable
data class FollowRequest(val followed: Boolean)

@Serializable
data class ReportRequest(val target: ReportTarget, val targetId: String, val reason: ReportReason)

/** 关注了或取消关注某位作者 */
data class AuthorFollowChanged(val authorId: String, val followed: Boolean)

interface AuthorRepository {
    suspend fun profile(id: String): AppResult<AuthorProfile>
    suspend fun posts(id: String, cursor: String?, size: Int): AppResult<Page<Post>>
    /** 我关注的作者 */
    suspend fun following(cursor: String?, size: Int): AppResult<Page<AuthorProfile>>
    suspend fun follow(id: String, followed: Boolean): AppResult<AuthorProfile>
    suspend fun report(request: ReportRequest): AppResult<Unit>
}

class RemoteAuthorRepository(private val http: HttpClient) : AuthorRepository {
    override suspend fun profile(id: String) = http.get<ApiEnvelope<AuthorProfile>>("/authors/$id").unwrap()
    override suspend fun posts(id: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Post>>>("/authors/$id/posts", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun following(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<AuthorProfile>>>("/user/following", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun follow(id: String, followed: Boolean) =
        http.put<ApiEnvelope<AuthorProfile>>("/authors/$id/follow", jsonBody(FollowRequest(followed))).unwrap()
    override suspend fun report(request: ReportRequest) = http.post<ApiEnvelope<Boolean>>("/reports", jsonBody(request)).unwrap().map { }
}

/** 关注 / 取消关注 */
class ToggleFollowUseCase(private val repo: AuthorRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(profile: AuthorProfile): AppResult<AuthorProfile> =
        session.sameLogin { repo.follow(profile.author.id, !profile.followed) }.onSuccess { events.post(AuthorFollowChanged(it.author.id, it.followed)) }
}

/** 社区模块对外接口的实现 */
class CommunityApiImpl(private val authors: AuthorRepository) : CommunityApi {
    override suspend fun report(target: ReportTarget, targetId: String, reason: ReportReason) = authors.report(ReportRequest(target, targetId, reason))
}
