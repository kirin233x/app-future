package com.carai.app.domain.sentry

import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.Serializable

/** [urgent] 的用醒目颜色；[id] 是接口里的名字 */
enum class SentryEventType(val id: String, private val textId: String, val urgent: Boolean) {
    COLLISION("collision", textId = "sentry_event_type_collision", true),
    MOVED("moved", textId = "sentry_event_type_moved", true),
    DOOR("door", textId = "sentry_event_type_door", true),
    APPROACH("approach", textId = "sentry_event_type_approach", false),
    OTHER("other", textId = "sentry_event_type_other", false);

    val title: String get() = i18n(textId)


    companion object {
        fun of(id: String): SentryEventType = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

/** 哨兵模式录到的一次事件。[images] 是截图，[videoUrl] 为空表示没有录像或已过期 */
@Serializable
data class SentryEvent(
    val id: String,
    val type: String = "",
    val atMillis: Long = 0,
    val address: String = "",
    val images: List<String> = emptyList(),
    val videoUrl: String = "",
    val read: Boolean = false,
) {
    val kind: SentryEventType get() = SentryEventType.of(type)
}

/** 哨兵事件。画面里可能有路人，只在 App 内查看，不缓存到本机；录像地址由服务端给出有时效的 https 链接 */
interface SentryRepository {
    /** 新的在前 */
    suspend fun events(vin: String, cursor: String?, size: Int): AppResult<Page<SentryEvent>>
    /** 打开详情就算已读 */
    suspend fun event(vin: String, id: String): AppResult<SentryEvent>
    suspend fun delete(vin: String, id: String): AppResult<Unit>
}

class RemoteSentryRepository(private val http: HttpClient) : SentryRepository {
    override suspend fun events(vin: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<SentryEvent>>>("/vehicles/$vin/sentry-events", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
    override suspend fun event(vin: String, id: String) = http.get<ApiEnvelope<SentryEvent>>("/vehicles/$vin/sentry-events/$id").unwrap()
    override suspend fun delete(vin: String, id: String) = http.delete<ApiEnvelope<Boolean>>("/vehicles/$vin/sentry-events/$id").unwrap().map { }
}
