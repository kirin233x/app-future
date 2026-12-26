package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.community.CreatePostUseCase
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.community.PostDraftSession
import com.carai.app.domain.upload.UploadScene
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.pickPhotos
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.Uploader
import com.carai.app.uikit.components.rememberUploaderState
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 发帖：文字 + 图片 + 话题。参数 content 预填内容（助手带过来的）、topic 预选话题（话题页带过来的）；离开时可存草稿，下次继续写 */
@Page(Pages.POST_EDITOR)
internal class PostEditorPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val given = remember { params.optString("content") }
        val drafts = remember { PostDraftSession(graph.core.drafts, given) }
        val saved = drafts.saved
        var content by remember { mutableStateOf(saved?.content ?: given) }
        var topic by remember { mutableStateOf(params.optString("topic").ifEmpty { saved?.topic.orEmpty() }) }
        // 从话题页进来时，那个话题可能不在推荐里
        val topics = remember { (listOf(topic).filter { it.isNotEmpty() } + CreatePostUseCase.TOPICS).distinct() }
        var submitting by remember { mutableStateOf(false) }
        val photos = rememberUploaderState(CreatePostUseCase.MAX_IMAGES) { path, progress -> graph.uploadRepository.image(path, UploadScene.POST, progress) }
        remember(photos) { saved?.images?.let(photos::load) }

        fun leave() {
            scope.launch {
                val draft = PostDraft(content, photos.urls, topic)
                if (draft.isEmpty || draft == saved) {
                    if (draft.isEmpty) drafts.drop()
                    return@launch Router.back()
                }
                when (overlay.actionSheet(listOf(SheetAction(if (drafts.savingReplaces) tr("保存草稿（替换上一篇）", "Save draft (replaces the previous one)") else tr("保存草稿", "Save draft")), SheetAction(tr("不保存", "Don't save"), destructive = true)), tr("要保留写了一半的内容吗？", "Keep what you've written?"))) {
                    0 -> drafts.save(draft)
                    1 -> drafts.drop()
                    else -> return@launch
                }
                Router.back()
            }
        }

        fun publish() {
            when {
                photos.isUploading -> return overlay.toast(tr("图片还在上传，请稍等", "Images are still uploading. Please wait."))
                photos.hasFailed -> return overlay.toast(tr("有图片上传失败，请重试或删除", "Some images failed to upload. Retry or remove them."))
            }
            scope.launch {
                submitting = true
                graph.community.createPost(PostDraft(content, photos.urls, topic)).onSuccess {
                    drafts.drop()
                    overlay.toastSuccess(tr("已发布", "Posted"))
                    // 从助手进来时，发布后看到帖子；从社区进来时回到列表顶部
                    if (given.isNotEmpty()) Router.replace(Pages.POST_DETAIL, mapOf("id" to it.id)) else Router.back()
                }.onFailure { overlay.toast(it.userMessage) }
                submitting = false
            }
        }

        BackHandler { leave() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("发动态", "New post"), topInset, onBack = { leave() }) {
                AppButton(tr("发布", "Post"), size = ButtonSize.Small, loading = submitting, enabled = content.isNotBlank() || photos.items.isNotEmpty()) { publish() }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "content") {
                    AppCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppTextArea(content, { content = it }, tr("分享你的用车故事", "Share your story"), maxLength = CreatePostUseCase.MAX_LENGTH, minHeight = 160.dp, maxHeight = 320.dp)
                            Uploader(photos, columns = 3, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { scope.launch { photos.add(pickPhotos(graph, overlay, photos.remaining)) } }
                        }
                    }
                }
                item(key = "topic") {
                    AppCard(tr("添加话题", "Add topic")) {
                        ChipGroup(topics, setOf(topics.indexOf(topic)), { s -> topic = s.firstOrNull()?.let(topics::get).orEmpty() })
                    }
                }
            }
        }
    }
}
