package com.carai.app.domain.community

import com.carai.app.core.i18n.tr
import com.carai.app.core.recent.DraftBox
import com.carai.app.core.event.EventBus
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import kotlinx.serialization.Serializable

/** 新帖子发布成功，社区列表据此插到最前面 */
data class PostPublished(val post: Post)

/** 没写完的帖子，存草稿箱。图片是已上传的地址 */
@Serializable
data class PostDraft(val content: String = "", val images: List<String> = emptyList(), val topic: String = "") {
    val isEmpty: Boolean get() = content.isBlank() && images.isEmpty()

    companion object { const val KEY = "post" }
}

/**
 * 发帖页用的草稿。[given] 是带进来的内容（如助手里说的话）：有内容时写的是另一篇，
 * 不载入也不删除之前没写完的草稿，只有用户选择保存时才替换它。
 */
class PostDraftSession(private val drafts: DraftBox, private val given: String) {
    val saved: PostDraft? = if (given.isEmpty()) stored() else null
    /** 保存会替换掉另一篇草稿，要告诉用户 */
    val savingReplaces: Boolean get() = given.isNotEmpty() && stored() != null

    fun save(draft: PostDraft) = drafts.save(PostDraft.KEY, draft, PostDraft.serializer())

    /** 发布了、清空了或选了不保存 */
    fun drop() { if (given.isEmpty()) drafts.remove(PostDraft.KEY) }

    private fun stored() = drafts.load(PostDraft.KEY, PostDraft.serializer())
}

/** 发帖：至少有文字或图片 */
class CreatePostUseCase(private val repo: CommunityRepository, private val events: EventBus) {
    suspend operator fun invoke(draft: PostDraft): AppResult<Post> {
        val error = when {
            draft.isEmpty -> tr("写点什么，或者加张图片", "Write something or add a photo")
            draft.content.length > MAX_LENGTH -> tr("最多 $MAX_LENGTH 字", "Up to $MAX_LENGTH characters")
            draft.images.size > MAX_IMAGES -> tr("最多 $MAX_IMAGES 张图片", "Up to $MAX_IMAGES images")
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return repo.create(CreatePostRequest(draft.content.trim(), draft.images, draft.topic)).onSuccess { events.post(PostPublished(it)) }
    }

    companion object {
        const val MAX_LENGTH = 1000
        const val MAX_IMAGES = 9
        /** 可选话题；接口就绪后改为服务端下发 */
        val TOPICS = listOf("自驾游", "用车心得", "智能驾驶", "改装", "充电攻略")
    }
}
