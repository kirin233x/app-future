package com.carai.app.domain.community

import com.carai.app.core.event.EventBus
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.api.PageDto
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.message.NotificationSettings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 作者主页的信息 */
@Serializable
data class AuthorProfile(val author: Author, val bio: String = "", val followers: Int = 0, val following: Int = 0, val posts: Int = 0, val followed: Boolean = false)

@Serializable
data class FollowRequest(val followed: Boolean)

@Serializable
enum class ReportTarget { @SerialName("post") POST, @SerialName("comment") COMMENT, @SerialName("author") AUTHOR, @SerialName("review") REVIEW }

@Serializable
enum class ReportReason(val title: String) {
    @SerialName("spam") SPAM("广告或垃圾信息"), @SerialName("abuse") ABUSE("辱骂、骚扰"), @SerialName("illegal") ILLEGAL("违法违规"),
    @SerialName("false_info") FALSE_INFO("不实信息"), @SerialName("infringement") INFRINGEMENT("侵犯隐私或版权"), @SerialName("other") OTHER("其他"),
}

@Serializable
data class ReportRequest(val target: ReportTarget, val targetId: String, val reason: ReportReason)

/** 关注了或取消关注某位作者 */
data class AuthorFollowChanged(val authorId: String, val followed: Boolean)

/** 屏蔽了某位作者，各列表据此移除 TA 的内容 */
data class AuthorBlocked(val authorId: String)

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
class ToggleFollowUseCase(private val repo: AuthorRepository, private val events: EventBus) {
    suspend operator fun invoke(profile: AuthorProfile): AppResult<AuthorProfile> =
        repo.follow(profile.author.id, !profile.followed).onSuccess { events.post(AuthorFollowChanged(it.author.id, it.followed)) }
}

/** 屏蔽作者。名单和「通知设置 › 屏蔽的人」是同一份，在那里解除；TA 的消息、帖子、评论都不再出现 */
class BlockAuthorUseCase(private val settings: NotificationSettings, private val events: EventBus) {
    operator fun invoke(author: Author) {
        settings.block(MessageSender(author.id, author.name, author.avatar))
        events.post(AuthorBlocked(author.id))
    }
}
