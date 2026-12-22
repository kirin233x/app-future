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
import kotlinx.serialization.Serializable

@Serializable
data class Author(val id: String, val name: String, val avatar: String = "", val badge: String = "")

@Serializable
data class Post(
    val id: String,
    val author: Author,
    val content: String,
    val images: List<String> = emptyList(),
    val topic: String = "",
    val likes: Int = 0,
    val comments: Int = 0,
    val liked: Boolean = false,
    val createdAtMillis: Long = 0,
)

@Serializable
data class Comment(val id: String, val author: Author, val content: String, val createdAtMillis: Long = 0)

/** 社区频道（顶部 Tab）；[id] 为接口参数 */
enum class FeedChannel(val id: String, val title: String) {
    RECOMMEND("recommend", "推荐"), FOLLOWING("following", "关注"), NEWS("news", "资讯")
}

@Serializable
data class LikeRequest(val liked: Boolean)

interface CommunityRepository {
    suspend fun feed(channel: FeedChannel, cursor: String?, size: Int): AppResult<Page<Post>>
    suspend fun post(id: String): AppResult<Post>
    suspend fun comments(postId: String, cursor: String?, size: Int): AppResult<Page<Comment>>
    suspend fun like(postId: String, liked: Boolean): AppResult<Post>
}

class RemoteCommunityRepository(private val http: HttpClient) : CommunityRepository {
    override suspend fun feed(channel: FeedChannel, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Post>>>("/posts", mapOf("channel" to channel.id, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun post(id: String) = http.get<ApiEnvelope<Post>>("/posts/$id").unwrap()

    override suspend fun comments(postId: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Comment>>>("/posts/$postId/comments", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun like(postId: String, liked: Boolean) =
        http.put<ApiEnvelope<Post>>("/posts/$postId/like", jsonBody(LikeRequest(liked))).unwrap()
}

/** 帖子内容变化（点赞、编辑），列表页与详情页据此互相同步 */
data class PostChanged(val post: Post)

class ToggleLikeUseCase(private val repo: CommunityRepository, private val events: EventBus) {
    suspend operator fun invoke(post: Post): AppResult<Post> =
        repo.like(post.id, !post.liked).onSuccess { events.post(PostChanged(it)) }
}
