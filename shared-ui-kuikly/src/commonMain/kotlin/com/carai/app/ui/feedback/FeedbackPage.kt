package com.carai.app.ui.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.feedback.FeedbackDraft
import com.carai.app.domain.feedback.FeedbackType
import com.carai.app.domain.feedback.SubmitFeedbackUseCase
import com.carai.app.domain.upload.UploadScene
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.pickPhotos
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.Uploader
import com.carai.app.uikit.components.rememberUploaderState
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 意见反馈。参数 content 预填内容（助手带过来的）；没提交的内容自动存草稿 */
@Page(Pages.FEEDBACK)
internal class FeedbackPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val vm = rememberViewModel { graph.user.feedbackViewModel(params.optString("content"), it) }
        val submitting by vm.submitting.collectAsState()
        var draft by remember(vm) { mutableStateOf(vm.draft) }
        var withDevice by remember { mutableStateOf(true) }
        var withLogs by remember { mutableStateOf(true) }
        val photos = rememberUploaderState(SubmitFeedbackUseCase.MAX_IMAGES) { path, progress -> graph.uploadRepository.image(path, UploadScene.FEEDBACK, progress) }
        DisposableEffect(vm) { onDispose { vm.saveDraft() } }

        fun edit(new: FeedbackDraft) {
            draft = new
            vm.edit(new)
        }

        fun submit() {
            when {
                photos.isUploading -> return overlay.toast(i18n("common_images_uploading"))
                photos.hasFailed -> return overlay.toast(i18n("common_images_failed"))
            }
            scope.launch {
                vm.submit(photos.urls, withDevice, withLogs).onSuccess {
                    if (overlay.confirm(i18n("feedback_received"), i18n("feedback_submitted_hint"), confirmText = i18n("feedback_view_progress"), cancelText = i18n("feedback_ok"))) Router.replace(Pages.FEEDBACK_HISTORY) else Router.back()
                }.onFailure { overlay.toast(it.userMessage) }
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_feedback"), topInset, actions = listOf(TopBarAction(i18n("feedback_my_feedback"), AppIcons.HISTORY) { Router.push(Pages.FEEDBACK_HISTORY) }))
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "type") {
                    AppCard(i18n("feedback_type")) {
                        ChipGroup(FeedbackType.entries.map { it.title }, setOfNotNull(draft.type?.ordinal), { s -> edit(draft.copy(type = s.firstOrNull()?.let { FeedbackType.entries[it] })) })
                    }
                }
                item(key = "content") {
                    AppCard(i18n("feedback_description")) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppTextArea(draft.content, { edit(draft.copy(content = it)) }, i18n("feedback_description_hint"), maxLength = SubmitFeedbackUseCase.MAX_LENGTH, minHeight = 120.dp)
                            Uploader(photos, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { scope.launch { photos.add(pickPhotos(graph, overlay, photos.remaining)) } }
                        }
                    }
                }
                item(key = "contact") {
                    AppCard(i18n("feedback_contact")) { AppTextField(draft.contact, { edit(draft.copy(contact = it)) }, i18n("feedback_contact_hint"), maxLength = 40) }
                }
                item(key = "diagnostics") {
                    CellGroup {
                        SwitchItem(i18n("feedback_include_device_info"), withDevice, { withDevice = it }, description = i18n("feedback_device_info_hint"))
                        SwitchItem(i18n("feedback_include_logs"), withLogs, { withLogs = it }, description = i18n("feedback_logs_hint"))
                    }
                }
            }
            BottomActionBar(bottomInset) {
                AppButton(i18n("feedback_submit"), Modifier.fillMaxWidth(), loading = submitting, enabled = draft.content.isNotBlank()) { submit() }
            }
        }
    }
}
