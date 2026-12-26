package com.carai.app.domain.feedback

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FeedbackType(private val textId: String, internal val keywords: List<String>) {
    @SerialName("vehicle") VEHICLE(textId = "feedback_type_vehicle", listOf("车", "空调", "充电", "胎压", "续航", "钥匙", "座椅", "方向盘", "蓝牙", "导航")),
    @SerialName("app") APP(textId = "feedback_type_app", listOf("闪退", "app", "加载", "登录", "页面", "字体", "卡")),
    @SerialName("service") SERVICE(textId = "feedback_type_service", listOf("客服", "门店", "师傅", "服务", "态度", "保养", "价格")),
    @SerialName("suggestion") SUGGESTION(textId = "feedback_type_suggestion", listOf("建议", "希望", "增加", "能不能", "想要", "支持")),
    @SerialName("other") OTHER(textId = "feedback_type_other", emptyList());

    val title: String get() = i18n(textId)


    companion object {
        /** 按内容猜一个类型，用户可以改。建议和投诉的措辞更明确，优先判断 */
        fun guess(content: String): FeedbackType =
            listOf(SUGGESTION, SERVICE, APP, VEHICLE).firstOrNull { t -> t.keywords.any { it in content.lowercase() } } ?: OTHER
    }
}

@Serializable
enum class FeedbackStatus(private val textId: String) {
    @SerialName("submitted") SUBMITTED(textId = "feedback_status_submitted"),
    @SerialName("processing") PROCESSING(textId = "feedback_status_processing"),
    @SerialName("replied") REPLIED(textId = "feedback_status_replied");

    val title: String get() = i18n(textId)
}

/** @param diagnostics 设备与版本信息；[logUrl] 日志的地址。都要用户同意附带才有 */
@Serializable
data class FeedbackRequest(
    val type: FeedbackType, val content: String, val images: List<String> = emptyList(),
    val contact: String = "", val diagnostics: Map<String, String> = emptyMap(), val logUrl: String = "",
)

@Serializable
data class Feedback(
    val id: String, val type: FeedbackType, val content: String, val images: List<String> = emptyList(),
    val status: FeedbackStatus = FeedbackStatus.SUBMITTED, val reply: String = "", val createdAtMillis: Long = 0,
)

/** 没写完的内容，存草稿箱 */
@Serializable
data class FeedbackDraft(val type: FeedbackType? = null, val content: String = "", val contact: String = "") {
    /** 带着内容（如助手里说的话）进来时，接在没写完的后面，不覆盖 */
    fun plus(given: String): FeedbackDraft {
        val text = if (content.isBlank() || given in content) content.ifBlank { given } else "$content\n\n$given"
        return copy(type = type ?: FeedbackType.guess(text), content = text)
    }

    companion object { const val KEY = "feedback" }
}

interface FeedbackRepository {
    suspend fun submit(request: FeedbackRequest): AppResult<Feedback>
    suspend fun history(cursor: String?, size: Int): AppResult<Page<Feedback>>
}

class RemoteFeedbackRepository(private val http: HttpClient) : FeedbackRepository {
    override suspend fun submit(request: FeedbackRequest) = http.post<ApiEnvelope<Feedback>>("/feedback", jsonBody(request)).unwrap()
    override suspend fun history(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<Feedback>>>("/feedback", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
}

/** 提交反馈：校验内容后再发 */
class SubmitFeedbackUseCase(private val repo: FeedbackRepository) {
    suspend operator fun invoke(request: FeedbackRequest): AppResult<Feedback> {
        val content = request.content.trim()
        val error = when {
            content.length < MIN_LENGTH -> i18n("feedback_content_too_short")
            content.length > MAX_LENGTH -> i18n("common_max_length", MAX_LENGTH)
            request.images.size > MAX_IMAGES -> i18n("common_max_images", MAX_IMAGES)
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return repo.submit(request.copy(content = content, contact = request.contact.trim()))
    }

    companion object {
        const val MIN_LENGTH = 5
        const val MAX_LENGTH = 500
        const val MAX_IMAGES = 6
    }
}
