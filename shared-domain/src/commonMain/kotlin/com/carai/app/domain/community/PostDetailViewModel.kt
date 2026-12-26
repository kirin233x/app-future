package com.carai.app.domain.community

import com.carai.app.core.event.EventBus
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.contract.BrowsingApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [error] 只在还没有内容时显示成错误页；[closed]：帖子已删除或作者被屏蔽，页面应当关闭 */
data class PostDetailState(
    val post: Post? = null,
    val error: AppError? = null,
    val closed: Boolean = false,
)

/**
 * 帖子详情的状态和操作。ViewModel 的样板，写法说明见 docs/guide/viewmodel.md。
 *
 * 帖子内容只有一个更新入口：点赞、收藏、评论的结果都由用例发 [PostChanged]，这里收到后更新，
 * 所以列表页点的赞、断网时排队的赞最后被拒绝，详情页也会跟着变。
 */
class PostDetailViewModel(
    private val postId: String,
    private val scope: CoroutineScope,
    private val repo: CommunityRepository,
    private val browsing: BrowsingApi,
    private val events: EventBus,
    private val toggleLike: ToggleLikeUseCase,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val deletePost: DeletePostUseCase,
    private val addComment: AddCommentUseCase,
    private val deleteComment: DeleteCommentUseCase,
) {
    private val _state = MutableStateFlow(PostDetailState())
    val state: StateFlow<PostDetailState> = _state.asStateFlow()

    val comments = Paginator<Comment>(scope, keyOf = { it.id }) { cursor, size -> repo.comments(postId, cursor, size) }

    /** 没发出去的评论：回复的评论 id（直接评论帖子为 null）→ 内容 */
    private val drafts = mutableMapOf<String?, String>()
    private var loading: Job? = null

    init {
        observe(events.events<PostChanged>()) { e -> if (e.post.id == postId) _state.update { it.copy(post = e.post) } }
        observe(events.events<PostDeleted>()) { e -> if (e.id == postId) close() }
        observe(events.events<AuthorBlocked>()) { e ->
            if (_state.value.post?.author?.id == e.authorId) close()
            else comments.update { list -> list.filterNot { it.author.id == e.authorId } }
        }
        load()
        comments.refresh()
    }

    /** 加载帖子；失败后重试也用它 */
    fun load() {
        loading?.cancel()
        _state.update { it.copy(error = null) }
        loading = scope.launch {
            repo.post(postId)
                .onSuccess { post -> _state.update { it.copy(post = post) }; browsing.record(post) }
                .onFailure { e -> _state.update { it.copy(error = e) } }
        }
    }

    suspend fun like(): AppResult<Post> = withPost { toggleLike(it) }

    suspend fun favorite(): AppResult<Post> = withPost { toggleFavorite(it) }

    suspend fun delete(): AppResult<Unit> = withPost { deletePost(it) }

    /** 上次没发出去的内容，打开输入框时填进去 */
    fun draft(replyTo: Comment?): String = drafts[replyTo?.id].orEmpty()

    /** 发表评论，新评论排在最前。失败时内容留在 [draft] */
    suspend fun comment(text: String, replyTo: Comment?): AppResult<Comment> = withPost { post ->
        drafts[replyTo?.id] = text
        addComment(post, text, replyTo).onSuccess { c ->
            drafts.remove(replyTo?.id)
            comments.update { listOf(c) + it }
        }
    }

    suspend fun delete(comment: Comment): AppResult<Unit> = withPost { post ->
        deleteComment(post, comment).onSuccess { comments.update { list -> list.filterNot { it.id == comment.id } } }
    }

    private fun close() = _state.update { it.copy(closed = true) }

    private fun <T> observe(flow: Flow<T>, action: (T) -> Unit) {
        scope.launch { flow.collect { action(it) } }
    }

    private suspend fun <T> withPost(action: suspend (Post) -> AppResult<T>): AppResult<T> =
        _state.value.post?.let { action(it) } ?: AppResult.Failure(AppError.Validation(tr("帖子还没加载出来", "The post hasn't loaded yet")))
}
