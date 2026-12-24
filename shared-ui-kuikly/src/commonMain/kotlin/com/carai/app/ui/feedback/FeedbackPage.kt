package com.carai.app.ui.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.feedback.FeedbackDraft
import com.carai.app.domain.feedback.FeedbackRequest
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
import com.carai.app.uikit.components.overlay.keyboardPadding
import com.carai.app.uikit.components.rememberUploaderState
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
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
        val drafts = graph.core.drafts
        val draft = remember {
            val given = params.optString("content")
            if (given.isNotEmpty()) FeedbackDraft(FeedbackType.guess(given), given) else drafts.load(FeedbackDraft.KEY, FeedbackDraft.serializer()) ?: FeedbackDraft()
        }
        var type by remember { mutableStateOf(draft.type) }
        var content by remember { mutableStateOf(draft.content) }
        var contact by remember { mutableStateOf(draft.contact) }
        var diagnostics by remember { mutableStateOf(true) }
        var submitting by remember { mutableStateOf(false) }
        var submitted by remember { mutableStateOf(false) }
        val photos = rememberUploaderState(SubmitFeedbackUseCase.MAX_IMAGES) { path, progress -> graph.uploadRepository.image(path, UploadScene.FEEDBACK, progress) }

        fun save() {
            if (submitted) return
            if (content.isBlank()) drafts.remove(FeedbackDraft.KEY) else drafts.save(FeedbackDraft.KEY, FeedbackDraft(type, content, contact), FeedbackDraft.serializer())
        }
        LaunchedEffect(type, content, contact) { kotlinx.coroutines.delay(DRAFT_DELAY_MS); save() }
        DisposableEffect(Unit) { onDispose { save() } }

        fun submit() {
            when {
                photos.isUploading -> return overlay.toast("图片还在上传，请稍等")
                photos.hasFailed -> return overlay.toast("有图片上传失败，请重试或删除")
            }
            scope.launch {
                submitting = true
                val request = FeedbackRequest(type ?: FeedbackType.guess(content), content, photos.urls, contact, if (diagnostics) deviceDetails() else emptyMap())
                graph.submitFeedback(request).onSuccess {
                    submitted = true
                    drafts.remove(FeedbackDraft.KEY)
                    if (overlay.confirm("已收到，谢谢你", "处理进度会通过消息告诉你", confirmText = "查看进度", cancelText = "好的")) Router.replace(Pages.FEEDBACK_HISTORY) else Router.back()
                }.onFailure { overlay.toast(it.userMessage) }
                submitting = false
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg).keyboardPadding()) {
            AppTopBar("意见反馈", topInset, actions = listOf(TopBarAction("我的反馈", AppIcons.HISTORY) { Router.push(Pages.FEEDBACK_HISTORY) }))
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "type") {
                    AppCard("问题类型") {
                        ChipGroup(FeedbackType.entries.map { it.title }, setOfNotNull(type?.ordinal), { s -> type = s.firstOrNull()?.let { FeedbackType.entries[it] } })
                    }
                }
                item(key = "content") {
                    AppCard("描述") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppTextArea(content, { content = it }, "发生了什么？在哪个页面、做了什么操作时出现的？", maxLength = SubmitFeedbackUseCase.MAX_LENGTH, minHeight = 120.dp)
                            Uploader(photos, onPreview = { overlay.previewImages(photos.items.map { p -> p.preview }, it) }) { scope.launch { photos.add(pickPhotos(graph, overlay, photos.remaining)) } }
                        }
                    }
                }
                item(key = "contact") {
                    AppCard("联系方式") { AppTextField(contact, { contact = it }, "选填，手机号或微信", maxLength = 40) }
                }
                item(key = "diagnostics") {
                    CellGroup { SwitchItem("附带设备信息", diagnostics, { diagnostics = it }, description = "手机型号、系统和 App 版本，帮助我们更快定位问题") }
                }
            }
            BottomActionBar(bottomInset) {
                AppButton("提交", Modifier.fillMaxWidth(), loading = submitting, enabled = content.isNotBlank()) { submit() }
            }
        }
    }

    private fun deviceDetails(): Map<String, String> = graph.core.device.let {
        mapOf("platform" to it.platformName, "os" to it.osVersion, "app" to it.appVersion, "model" to it.deviceModel, "env" to graph.env.current.value.id)
    }

    private companion object { const val DRAFT_DELAY_MS = 800L }
}
