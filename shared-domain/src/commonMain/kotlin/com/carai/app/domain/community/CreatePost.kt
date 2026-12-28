package com.carai.app.domain.community

import com.carai.app.core.event.EventBus
import com.carai.app.core.crypto.Digest
import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.AppJson
import com.carai.app.core.recent.DraftBox
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Ids
import com.carai.app.domain.session.SessionManager
import kotlinx.serialization.Serializable

/** 新帖子发布成功，社区列表据此插到最前面 */
data class PostPublished(val post: Post)

/**
 * 没写完的帖子，存草稿箱。
 * @param images 已上传的地址
 * @param pending 还没传完的照片（文件名），由 `graph.uploads` 继续传，归属是 [group]
 */
@Serializable
data class PostDraft(val content: String = "", val images: List<String> = emptyList(), val topic: String = "", val id: String = "", val pending: List<String> = emptyList()) {
    val isEmpty: Boolean get() = content.isBlank() && images.isEmpty() && pending.isEmpty()
    val group: String get() = GROUP + id

    companion object {
        const val KEY = "post"
        const val GROUP = "post."
    }
}

/**
 * 发帖页用的草稿。[given] 是带进来的内容（如助手里说的话）：有内容时写的是另一篇，
 * 不载入也不删除之前没写完的草稿，只有用户选择保存时才替换它。
 * [release]：这篇的照片不再需要了，参数是 [PostDraft.group]。
 */
class PostDraftSession(private val drafts: DraftBox, private val given: String, private val release: (String) -> Unit = {}) {
    val saved: PostDraft? = if (given.isEmpty()) stored() else null
    /** 正在写的这一篇；重新打开草稿时不变 */
    val id: String = saved?.id?.ifEmpty { null } ?: Ids.uuid()
    /** 可以边写边存。写的是另一篇时不行，会替换掉之前的 */
    val autoSaves: Boolean get() = given.isEmpty()
    /** 保存会替换掉另一篇草稿，要告诉用户 */
    val savingReplaces: Boolean get() = given.isNotEmpty() && stored() != null

    fun save(draft: PostDraft) {
        stored()?.takeIf { it.id != draft.id }?.let { release(it.group) }
        drafts.save(PostDraft.KEY, draft, PostDraft.serializer())
    }

    /** 发布了、清空了或选了不保存 */
    fun drop() {
        release(PostDraft.GROUP + id)
        if (given.isEmpty()) drafts.remove(PostDraft.KEY)
    }

    private fun stored() = drafts.load(PostDraft.KEY, PostDraft.serializer())
}

/** 发帖：至少有文字或图片 */
class CreatePostUseCase(private val repo: CommunityRepository, private val session: SessionManager, private val events: EventBus) {
    suspend operator fun invoke(draft: PostDraft): AppResult<Post> {
        val error = when {
            draft.isEmpty -> i18n("community_empty_post")
            draft.content.length > MAX_LENGTH -> i18n("common_max_length", MAX_LENGTH)
            draft.images.size > MAX_IMAGES -> i18n("common_max_images", MAX_IMAGES)
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        val request = CreatePostRequest(draft.content.trim(), draft.images, draft.topic)
        // 发出去了但没收到结果时再点一次，不会变成两篇；改过内容就是新的一篇
        return session.sameLogin { repo.create(request, Digest.sha256Hex(draft.id.ifEmpty { Ids.uuid() } + AppJson.encodeToString(CreatePostRequest.serializer(), request))) }.onSuccess { events.post(PostPublished(it)) }
    }

    companion object {
        const val MAX_LENGTH = 1000
        const val MAX_IMAGES = 9
        /** 可选话题；接口就绪后改为服务端下发 */
        val TOPICS = listOf("自驾游", "用车心得", "智能驾驶", "改装", "充电攻略")
    }
}
