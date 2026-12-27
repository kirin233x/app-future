package com.carai.app.domain.feedback

import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.i18n.i18n
import com.carai.app.core.log.FileLogSink
import com.carai.app.core.log.Logger
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.recent.DraftBox
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.trace.Tracer
import com.carai.app.domain.upload.UploadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 意见反馈：恢复草稿、自动保存、提交。
 * 输入框里的字由页面显示，每次变化通过 [edit] 告诉这里；[given] 是从别处带来的内容（如助手里说的话）。
 */
class FeedbackViewModel(
    given: String,
    private val scope: CoroutineScope,
    private val drafts: DraftBox,
    private val submitFeedback: SubmitFeedbackUseCase,
    private val device: DeviceInfo,
    private val env: EnvironmentManager,
    private val fileLog: FileLogSink,
    private val uploads: UploadRepository,
    private val tracer: Tracer,
) {
    private val log = Logger("Feedback")

    /** 现在填的内容；页面打开时用它填好各个输入框 */
    var draft: FeedbackDraft = (drafts.load(FeedbackDraft.KEY, FeedbackDraft.serializer()) ?: FeedbackDraft()).let { if (given.isEmpty()) it else it.plus(given) }
        private set

    private val _submitting = MutableStateFlow(false)
    val submitting: StateFlow<Boolean> = _submitting.asStateFlow()

    private var submitted = false
    private var saving: Job? = null

    /** 停止输入一会儿后自动存草稿 */
    fun edit(new: FeedbackDraft) {
        draft = new
        saving?.cancel()
        saving = scope.launch { delay(SAVE_DELAY_MS); saveDraft() }
    }

    /** 立即保存，离开页面时调用。已经提交的不再保存 */
    fun saveDraft() {
        if (submitted) return
        if (draft.content.isBlank()) drafts.remove(FeedbackDraft.KEY) else drafts.save(FeedbackDraft.KEY, draft, FeedbackDraft.serializer())
    }

    /** [images] 为上传后的地址；[withDevice] / [withLogs]：用户同意附带设备信息 / 最近的日志。没选类型时按内容猜一个 */
    suspend fun submit(images: List<String>, withDevice: Boolean, withLogs: Boolean): AppResult<Feedback> {
        if (_submitting.value) return AppResult.Failure(AppError.Validation(i18n("common_submitting")))
        _submitting.value = true
        try {
            val d = draft
            return submitFeedback(FeedbackRequest(d.type ?: FeedbackType.guess(d.content), d.content, images, d.contact, if (withDevice) deviceDetails() else emptyMap(), if (withLogs) uploadLogs() else ""))
                .onSuccess {
                    submitted = true
                    drafts.remove(FeedbackDraft.KEY)
                }
        } finally {
            _submitting.value = false
        }
    }

    /** 日志传不上去不影响提交反馈 */
    private suspend fun uploadLogs(): String {
        val paths = fileLog.export()
        if (paths.isEmpty()) return ""
        return uploads.logs(paths).onFailure { log.w("日志上传失败：${it.message}") }.getOrNull().orEmpty()
    }

    private fun deviceDetails() = mapOf(
        "platform" to device.platformName, "os" to device.osVersion, "app" to "${device.appVersion} (${device.versionCode})", "channel" to device.channel, "device_id" to device.deviceId, "model" to device.deviceModel, "env" to env.current.value.id,
        // 服务端按它找到用户最近几次操作对应的请求
        "traces" to tracer.records.value.takeLast(5).joinToString { "${it.name} ${it.status} ${it.traceId}" },
    )

    private companion object { const val SAVE_DELAY_MS = 800L }
}
