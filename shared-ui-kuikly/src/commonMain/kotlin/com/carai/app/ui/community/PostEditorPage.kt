package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.Paths
import com.carai.app.domain.community.CreatePostUseCase
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.upload.UploadScene
import com.carai.app.domain.upload.UploadState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 发帖：文字 + 图片 + 话题。参数 content 预填内容（助手带过来的）、topic 预选话题（话题页带过来的）；离开时可存草稿，下次继续写 */
@Page(Pages.POST_EDITOR)
internal class PostEditorPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val given = remember { params.optString("content") }
        val drafts = remember { graph.community.postDraft(given) }
        val saved = drafts.saved
        var content by remember { mutableStateOf(saved?.content ?: given) }
        var topic by remember { mutableStateOf(params.optString("topic").ifEmpty { saved?.topic.orEmpty() }) }
        // 从话题页进来时，那个话题可能不在推荐里
        val topics = remember { (listOf(topic).filter { it.isNotEmpty() } + CreatePostUseCase.TOPICS).distinct() }
        var submitting by remember { mutableStateOf(false) }
        val group = PostDraft.GROUP + drafts.id
        val uploads = graph.uploads
        val photos = rememberUploaderState(
            CreatePostUseCase.MAX_IMAGES, parallel = CreatePostUseCase.MAX_IMAGES,
            onPause = { uploads.pause(group, Paths.fileName(it)) }, onRemove = { uploads.remove(group, Paths.fileName(it)) },
        ) { path, progress -> uploads.upload(group, Paths.fileName(path), UploadScene.POST, progress) }
        remember(photos) {
            saved?.images?.let(photos::load)
            val paused = uploads.tasks.value.filter { it.group == group && it.state == UploadState.PAUSED }.map { it.file }
            saved?.pending?.forEach { photos.restore(uploads.path(group, it), paused = it in paused) }
        }
        val draft = PostDraft(content, photos.urls, topic, drafts.id, photos.unfinished.map(Paths::fileName))
        // 已经发布或放弃，不能再自动存回去
        var closed by remember { mutableStateOf(false) }
        LaunchedEffect(draft) {
            delay(SAVE_DELAY_MS)
            if (!closed && drafts.autoSaves && !draft.isEmpty && draft != saved) drafts.save(draft)
        }

        /** 先移到不会被清理的目录，离开页面、重启后还能接着传 */
        fun addPhotos() {
            scope.launch {
                val picked = pickPhotos(graph, overlay, photos.remaining)
                val kept = picked.mapNotNull { uploads.keep(group, it) }
                if (kept.size < picked.size) overlay.toast(i18n("common_images_keep_failed"))
                photos.add(kept.map { uploads.path(group, it) })
            }
        }

        fun leave() {
            scope.launch {
                if (draft.isEmpty || draft == saved) {
                    if (draft.isEmpty) { closed = true; drafts.drop() }
                    return@launch Router.back()
                }
                when (overlay.actionSheet(listOf(SheetAction(if (drafts.savingReplaces) i18n("community_replace_draft") else i18n("community_save_draft")), SheetAction(i18n("community_dont_save"), destructive = true)), i18n("community_confirm_keep_draft"))) {
                    0 -> drafts.save(draft)
                    1 -> { closed = true; drafts.drop() }
                    else -> return@launch
                }
                Router.back()
            }
        }

        fun publish() {
            when {
                photos.isUploading -> return overlay.toast(if (graph.core.network.isOnline) i18n("common_images_uploading") else i18n("common_images_offline"))
                photos.hasPaused -> return overlay.toast(i18n("common_images_paused"))
                photos.hasFailed -> return overlay.toast(i18n("common_images_failed"))
            }
            scope.launch {
                submitting = true
                graph.community.createPost(draft).onSuccess {
                    closed = true
                    drafts.drop()
                    overlay.toastSuccess(i18n("community_posted"))
                    // 从助手进来时，发布后看到帖子；从社区进来时回到列表顶部
                    if (given.isNotEmpty()) Router.replace(Pages.POST_DETAIL, mapOf("id" to it.id)) else Router.back()
                }.onFailure { overlay.showError(it) }
                submitting = false
            }
        }

        BackHandler { leave() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("community_new_post_title"), topInset, onBack = { leave() }) {
                AppButton(i18n("common_post"), size = ButtonSize.Small, loading = submitting, enabled = content.isNotBlank() || photos.items.isNotEmpty()) { publish() }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "content") {
                    AppCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppTextArea(content, { content = it }, i18n("community_share_your_story"), maxLength = CreatePostUseCase.MAX_LENGTH, minHeight = 160.dp, maxHeight = 320.dp)
                            Uploader(photos, columns = 3, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { addPhotos() }
                        }
                    }
                }
                item(key = "topic") {
                    AppCard(i18n("community_add_topic")) {
                        ChipGroup(topics, setOf(topics.indexOf(topic)), { s -> topic = s.firstOrNull()?.let(topics::get).orEmpty() })
                    }
                }
            }
        }
    }

    private companion object { const val SAVE_DELAY_MS = 800L }
}
