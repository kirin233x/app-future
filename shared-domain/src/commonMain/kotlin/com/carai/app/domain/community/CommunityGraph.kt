package com.carai.app.domain.community

import com.carai.app.domain.common.ModuleContext
import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupTask
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.CommunityApi
import com.carai.app.domain.contract.MessageApi
import kotlinx.coroutines.CoroutineScope

/** 社区：帖子、评论、作者 */
class CommunityGraph(private val ctx: ModuleContext, private val messageApi: MessageApi, private val browsingApi: BrowsingApi) : ModuleGraph() {
    private val core = ctx.core

    /** 对外接口 */
    val api: CommunityApi by lazy { CommunityApiImpl(authorRepository) }

    val communityRepository: CommunityRepository by lazy {
        RemoteCommunityRepository(
            ctx.apiClient, core.cache,
            pendingLike = { id -> core.offline.pending(LikeHandler.mergeKey(id), Post.serializer()) },
            isBlocked = { it in messageApi.blockedNow },
        )
    }
    val authorRepository: AuthorRepository by lazy { RemoteAuthorRepository(ctx.apiClient) }

    val createPost get() = CreatePostUseCase(communityRepository, ctx.session, core.events)
    val deletePost get() = DeletePostUseCase(communityRepository, ctx.session, core.events)
    val toggleLike get() = ToggleLikeUseCase(communityRepository, ctx.session, core.events, core.offline)
    val toggleFavorite get() = ToggleFavoriteUseCase(communityRepository, ctx.session, core.events)
    val addComment get() = AddCommentUseCase(communityRepository, ctx.session, core.events)
    val deleteComment get() = DeleteCommentUseCase(communityRepository, ctx.session, core.events)
    val toggleFollow get() = ToggleFollowUseCase(authorRepository, ctx.session, core.events)

    fun postDetailViewModel(postId: String, scope: CoroutineScope) = PostDetailViewModel(
        postId, scope, communityRepository, browsingApi, core.events, toggleLike, toggleFavorite, deletePost, addComment, deleteComment,
    )

    /** 发帖页的草稿，见 [PostDraftSession] */
    fun postDraft(given: String) = PostDraftSession(core.drafts, given, ctx.uploadQueue::finish)

    override val startupTasks get() = listOf(
        // 没存进草稿就被杀掉的，照片没人要了
        StartupTask("community_drafts", StartupStage.AFTER_PAGE) { ctx.uploadQueue.dropOrphans(PostDraft.GROUP, postDraft("").saved?.group) },
    )
    override val skills get() = listOf(CommunitySkill())
    override val offlineHandlers get() = listOf(LikeHandler(communityRepository, ctx.session, core.events))
}
