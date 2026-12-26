package com.carai.app.ui.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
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
        val photos = rememberUploaderState(SubmitFeedbackUseCase.MAX_IMAGES) { path, progress -> graph.uploadRepository.image(path, UploadScene.FEEDBACK, progress) }
        DisposableEffect(vm) { onDispose { vm.saveDraft() } }

        fun edit(new: FeedbackDraft) {
            draft = new
            vm.edit(new)
        }

        fun submit() {
            when {
                photos.isUploading -> return overlay.toast(tr("图片还在上传，请稍等", "Images are still uploading. Please wait."))
                photos.hasFailed -> return overlay.toast(tr("有图片上传失败，请重试或删除", "Some images failed to upload. Retry or remove them."))
            }
            scope.launch {
                vm.submit(photos.urls, withDevice).onSuccess {
                    if (overlay.confirm(tr("已收到，谢谢你", "Received. Thank you!"), tr("处理进度会通过消息告诉你", "We'll message you about the progress"), confirmText = tr("查看进度", "View progress"), cancelText = tr("好的", "OK"))) Router.replace(Pages.FEEDBACK_HISTORY) else Router.back()
                }.onFailure { overlay.toast(it.userMessage) }
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("意见反馈", "Feedback"), topInset, actions = listOf(TopBarAction(tr("我的反馈", "My feedback"), AppIcons.HISTORY) { Router.push(Pages.FEEDBACK_HISTORY) }))
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "type") {
                    AppCard(tr("问题类型", "Type")) {
                        ChipGroup(FeedbackType.entries.map { it.title }, setOfNotNull(draft.type?.ordinal), { s -> edit(draft.copy(type = s.firstOrNull()?.let { FeedbackType.entries[it] })) })
                    }
                }
                item(key = "content") {
                    AppCard(tr("描述", "Description")) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppTextArea(draft.content, { edit(draft.copy(content = it)) }, tr("发生了什么？在哪个页面、做了什么操作时出现的？", "What happened? Which page were you on and what were you doing?"), maxLength = SubmitFeedbackUseCase.MAX_LENGTH, minHeight = 120.dp)
                            Uploader(photos, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { scope.launch { photos.add(pickPhotos(graph, overlay, photos.remaining)) } }
                        }
                    }
                }
                item(key = "contact") {
                    AppCard(tr("联系方式", "Contact")) { AppTextField(draft.contact, { edit(draft.copy(contact = it)) }, tr("选填，手机号或微信", "Optional: phone or WeChat"), maxLength = 40) }
                }
                item(key = "diagnostics") {
                    CellGroup { SwitchItem(tr("附带设备信息", "Include device info"), withDevice, { withDevice = it }, description = tr("手机型号、系统和 App 版本，帮助我们更快定位问题", "Phone model, system and app version help us find the problem faster")) }
                }
            }
            BottomActionBar(bottomInset) {
                AppButton(tr("提交", "Submit"), Modifier.fillMaxWidth(), loading = submitting, enabled = draft.content.isNotBlank()) { submit() }
            }
        }
    }
}
