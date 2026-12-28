package com.carai.app.domain.community

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.unwrap
import com.carai.app.core.offline.DropReason
import com.carai.app.core.offline.OfflineHandler
import com.carai.app.core.offline.OfflineQueue
import com.carai.app.core.offline.OfflineTask
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.common.PageDto
import com.carai.app.domain.contract.Author
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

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
    val favorited: Boolean = false,
    /** 当前用户发布的，可以删除 */
    val mine: Boolean = false,
    val createdAtMillis: Long = 0,
)

/** [replyTo]：回复的是谁，直接评论帖子时为 null */
@Serializable
data class Comment(val id: String, val author: Author, val content: String, val createdAtMillis: Long = 0, val mine: Boolean = false, val replyTo: Author? = null)

/** 社区频道（顶部 Tab）；[id] 为接口参数 */
enum class FeedChannel(val id: String, private val textId: String) {
    RECOMMEND("recommend", textId = "feed_channel_recommend"), FOLLOWING("following", textId = "feed_channel_following"), NEWS("news", textId = "feed_channel_news");

    val title: String get() = i18n(textId)
}

/** 「我的」里的帖子列表；[id] 为页面参数，[path] 为接口路径 */
enum class MyPostList(val id: String, val path: String, private val textId: String) {
    PUBLISHED("published", "/user/posts", textId = "my_post_list_published"), FAVORITES("favorites", "/user/favorites", textId = "my_post_list_favorites");

    val title: String get() = i18n(textId)


    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: PUBLISHED }
}

@Serializable
data class FavoriteRequest(val favorited: Boolean)

@Serializable
data class LikeRequest(val liked: Boolean)

@Serializable
data class CreatePostRequest(val content: String, val images: List<String> = emptyList(), val topic: String = "")

@Serializable
data class CreateCommentRequest(val content: String, val replyToId: String? = null)

interface CommunityRepository {
    /** [key]：幂等键，重复提交时不变 */
    suspend fun create(request: CreatePostRequest, key: String): AppResult<Post>
    suspend fun feed(channel: FeedChannel, cursor: String?, size: Int): AppResult<Page<Post>>
    suspend fun post(id: String): AppResult<Post>
    suspend fun search(keyword: String, cursor: String?, size: Int): AppResult<Page<Post>>
    /** 话题下的帖子，新的在前 */
    suspend fun topicPosts(topic: String, cursor: String?, size: Int): AppResult<Page<Post>>
    suspend fun mine(list: MyPostList, cursor: String?, size: Int): AppResult<Page<Post>>
    suspend fun favorite(postId: String, favorited: Boolean): AppResult<Post>
    suspend fun delete(postId: String): AppResult<Unit>
    suspend fun comments(postId: String, cursor: String?, size: Int): AppResult<Page<Comment>>
    /** [replyToId]：回复哪条评论 */
    suspend fun addComment(postId: String, content: String, replyToId: String? = null): AppResult<Comment>
    suspend fun deleteComment(postId: String, commentId: String): AppResult<Unit>
    /** [idempotencyKey]：离线队列重放时传任务 id */
    suspend fun like(postId: String, liked: Boolean, idempotencyKey: String? = null): AppResult<Post>
    /** 当前信息流是离线缓存时为缓存时间（毫秒），是最新数据时为 null；页面据此显示「离线内容」提示 */
    val feedStaleSince: StateFlow<Long?>
}

/** 离线可看：每页成功后写缓存，断网时用上次的内容（点赞状态与用户有关，按用户隔离） */
class RemoteCommunityRepository(
    private val http: HttpClient,
    cache: CacheStore,
    /** 还没提交的离线点赞；服务端和缓存都不知道它，返回前要盖上去 */
    private val pendingLike: (postId: String) -> Post? = { null },
    /** 屏蔽的作者。服务端也会过滤，这里再过滤一遍，保证离线缓存和刚屏蔽时也看不到 */
    private val isBlocked: (authorId: String) -> Boolean = { false },
) : CommunityRepository {
    private val cache = cache.namespace("community", version = 1, perUser = true)
    private val _staleSince = MutableStateFlow<Long?>(null)
    override val feedStaleSince = _staleSince.asStateFlow()

    override suspend fun feed(channel: FeedChannel, cursor: String?, size: Int) =
        cache.fetch("feed:${channel.id}:${cursor.orEmpty()}:$size", PageDto.serializer(Post.serializer()), CACHE_AGE_MS) {
            http.get<ApiEnvelope<PageDto<Post>>>("/posts", mapOf("channel" to channel.id, "cursor" to cursor, "size" to size)).unwrap()
        }.onSuccess { _staleSince.value = if (it.stale) it.savedAtMillis else null }.map { r -> r.value.visible().toPage() }

    override suspend fun post(id: String) =
        cache.fetch("post:$id", Post.serializer(), CACHE_AGE_MS) { http.get<ApiEnvelope<Post>>("/posts/$id").unwrap() }.map { withPendingLike(it.value) }

    override suspend fun search(keyword: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Post>>>("/search/posts", mapOf("q" to keyword, "cursor" to cursor, "size" to size)).unwrap()
            .map { it.visible().toPage() }

    override suspend fun topicPosts(topic: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Post>>>("/topics/posts", mapOf("name" to topic, "cursor" to cursor, "size" to size)).unwrap()
            .map { it.visible().toPage() }

    override suspend fun mine(list: MyPostList, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Post>>>(list.path, mapOf("cursor" to cursor, "size" to size)).unwrap()
            .map { it.visible().toPage() }

    override suspend fun favorite(postId: String, favorited: Boolean) =
        http.put<ApiEnvelope<Post>>("/posts/$postId/favorite", jsonBody(FavoriteRequest(favorited))).unwrap().map(::withPendingLike)

    override suspend fun delete(postId: String) = http.delete<ApiEnvelope<Boolean>>("/posts/$postId").unwrap().map { }

    private fun PageDto<Post>.visible() = copy(items = items.filterNot { isBlocked(it.author.id) }.map(::withPendingLike))

    private fun withPendingLike(post: Post): Post {
        val pending = pendingLike(post.id) ?: return post
        return if (pending.liked == post.liked) post else post.toggleLike()
    }

    override suspend fun comments(postId: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Comment>>>("/posts/$postId/comments", mapOf("cursor" to cursor, "size" to size)).unwrap()
            .map { r -> r.copy(items = r.items.filterNot { isBlocked(it.author.id) }).toPage() }

    override suspend fun addComment(postId: String, content: String, replyToId: String?) =
        http.post<ApiEnvelope<Comment>>("/posts/$postId/comments", jsonBody(CreateCommentRequest(content, replyToId))).unwrap()

    override suspend fun deleteComment(postId: String, commentId: String) =
        http.delete<ApiEnvelope<Boolean>>("/posts/$postId/comments/$commentId").unwrap().map { }

    override suspend fun like(postId: String, liked: Boolean, idempotencyKey: String?) =
        http.put<ApiEnvelope<Post>>(
            "/posts/$postId/like", jsonBody(LikeRequest(liked)),
            headers = idempotencyKey?.let { mapOf(IDEMPOTENCY_KEY_HEADER to it) }.orEmpty(),
        ).unwrap()

    override suspend fun create(request: CreatePostRequest, key: String) =
        http.post<ApiEnvelope<Post>>("/posts", jsonBody(request), headers = mapOf(IDEMPOTENCY_KEY_HEADER to key)).unwrap()

    private companion object {
        const val CACHE_AGE_MS = 5 * 60_000L
    }
}

/** 帖子内容变化（点赞、编辑），列表页与详情页据此互相同步 */
data class PostChanged(val post: Post)

/** 帖子已删除，各个列表据此移除 */
data class PostDeleted(val id: String)

/** 收藏 / 取消收藏 */
class ToggleFavoriteUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(post: Post): AppResult<Post> = session.sameLogin { repo.favorite(post.id, !post.favorited) }.onSuccess { events.post(PostChanged(it)) }
}

/** 删除自己的帖子 */
class DeletePostUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(post: Post): AppResult<Unit> =
        if (!post.mine) AppResult.Failure(AppError.Validation(i18n("community_not_my_post")))
        else session.sameLogin { repo.delete(post.id) }.onSuccess { events.post(PostDeleted(post.id)) }
}

/** 点赞 / 取消。断网时先在界面上生效并进入离线队列，联网后提交 */
class ToggleLikeUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus, private val offline: OfflineQueue) {
    suspend operator fun invoke(post: Post): AppResult<Post> {
        val key = LikeHandler.mergeKey(post.id)
        if (!offline.hasPending(key)) {
            // 期间换了账号时是 Unauthorized，不会往下走到入队：那是新账号的队列
            val r = session.sameLogin { repo.like(post.id, !post.liked) }
            if (r is AppResult.Success) events.post(PostChanged(r.value))
            // 只有够不着服务器才入队；服务器明确拒绝时要告诉用户
            if (r !is AppResult.Failure || r.error !is AppError.Network) return r
        }
        val changed = post.toggleLike()
        offline.enqueue(LikeHandler.TYPE, changed, Post.serializer(), key)
            ?: return AppResult.Failure(AppError.Network("offline queue is full"))
        events.post(PostChanged(changed))
        return AppResult.Success(changed)
    }
}

/** 发表评论，[replyTo] 不为空时是回复；成功后各处的评论数一起更新 */
class AddCommentUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(post: Post, content: String, replyTo: Comment? = null): AppResult<Comment> {
        val text = content.trim()
        if (text.isEmpty()) return AppResult.Failure(AppError.Validation(i18n("community_empty_comment")))
        if (text.length > MAX_LENGTH) return AppResult.Failure(AppError.Validation(i18n("common_max_length", MAX_LENGTH)))
        return session.sameLogin { repo.addComment(post.id, text, replyTo?.id) }.onSuccess { events.post(PostChanged(post.copy(comments = post.comments + 1))) }
    }

    companion object { const val MAX_LENGTH = 200 }
}

/** 删除自己的评论 */
class DeleteCommentUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(post: Post, comment: Comment): AppResult<Unit> =
        if (!comment.mine) AppResult.Failure(AppError.Validation(i18n("community_not_my_comment")))
        else session.sameLogin { repo.deleteComment(post.id, comment.id) }.onSuccess { events.post(PostChanged(post.copy(comments = (post.comments - 1).coerceAtLeast(0)))) }
}

private fun Post.toggleLike() = copy(liked = !liked, likes = (likes + if (liked) -1 else 1).coerceAtLeast(0))

/** 离线点赞的提交；入队参数是点赞后的帖子 */
class LikeHandler(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) : OfflineHandler<Post>(TYPE, Post.serializer()) {
    override suspend fun execute(payload: Post, task: OfflineTask): AppResult<*> =
        session.sameLogin { repo.like(payload.id, payload.liked, task.id) }.onSuccess { events.post(PostChanged(it)) }

    override fun onDropped(payload: Post, reason: DropReason, error: AppError?) {
        events.post(PostChanged(payload.toggleLike()))
    }

    companion object {
        const val TYPE = "community.like"
        fun mergeKey(postId: String) = "like:$postId"
    }
}
