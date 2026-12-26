package com.carai.app.domain.feedback

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.CommonTexts
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FeedbackType(private val text: LocalText, internal val keywords: List<String>) {
    @SerialName("vehicle") VEHICLE(text(zh = "车辆问题", en = "Vehicle"), listOf("车", "空调", "充电", "胎压", "续航", "钥匙", "座椅", "方向盘", "蓝牙", "导航")),
    @SerialName("app") APP(text(zh = "App 问题", en = "App"), listOf("闪退", "app", "加载", "登录", "页面", "字体", "卡")),
    @SerialName("service") SERVICE(text(zh = "服务投诉", en = "Service complaint"), listOf("客服", "门店", "师傅", "服务", "态度", "保养", "价格")),
    @SerialName("suggestion") SUGGESTION(text(zh = "功能建议", en = "Suggestion"), listOf("建议", "希望", "增加", "能不能", "想要", "支持")),
    @SerialName("other") OTHER(text(zh = "其他", en = "Other"), emptyList());

    val title: String get() = text.value


    companion object {
        /** 按内容猜一个类型，用户可以改。建议和投诉的措辞更明确，优先判断 */
        fun guess(content: String): FeedbackType =
            listOf(SUGGESTION, SERVICE, APP, VEHICLE).firstOrNull { t -> t.keywords.any { it in content.lowercase() } } ?: OTHER
    }
}

@Serializable
enum class FeedbackStatus(private val text: LocalText) {
    @SerialName("submitted") SUBMITTED(text(zh = "已提交", en = "Submitted")),
    @SerialName("processing") PROCESSING(text(zh = "处理中", en = "Processing")),
    @SerialName("replied") REPLIED(text(zh = "已回复", en = "Replied"));

    val title: String get() = text.value
}

/** @param diagnostics 设备与版本信息，用户同意附带时才有 */
@Serializable
data class FeedbackRequest(
    val type: FeedbackType, val content: String, val images: List<String> = emptyList(),
    val contact: String = "", val diagnostics: Map<String, String> = emptyMap(),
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
            content.length < MIN_LENGTH -> FeedbackTexts.contentTooShort
            content.length > MAX_LENGTH -> CommonTexts.maxLength(MAX_LENGTH)
            request.images.size > MAX_IMAGES -> CommonTexts.maxImages(MAX_IMAGES)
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
