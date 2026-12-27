package com.carai.app.domain.message

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.Serializable

/** [ids] 为空表示 [category] 下全部；都为空表示所有消息 */
@Serializable
data class MarkReadRequest(val ids: List<String> = emptyList(), val category: String? = null)

interface MessageRepository {
    /** [category] 为 null 时返回全部 */
    suspend fun list(category: MessageCategory?, cursor: String?, size: Int): AppResult<Page<AppMessage>>
    /** 各类型的未读数，键是 [MessageType.id] */
    /** [fresh] 见 [DedupeInterceptor.FRESH]：收到新消息后用 */
    suspend fun unread(fresh: Boolean = false): AppResult<Map<String, Int>>
    suspend fun markRead(request: MarkReadRequest): AppResult<Boolean>
    suspend fun delete(id: String): AppResult<Boolean>
    suspend fun prefs(): AppResult<NotificationPrefs>
    suspend fun savePrefs(prefs: NotificationPrefs): AppResult<Boolean>
}

class RemoteMessageRepository(private val http: HttpClient) : MessageRepository {
    override suspend fun list(category: MessageCategory?, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<AppMessage>>>("/messages", mapOf("category" to category?.id, "cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun unread(fresh: Boolean) =
        http.get<ApiEnvelope<Map<String, Int>>>("/messages/unread", headers = if (fresh) DedupeInterceptor.FRESH else emptyMap()).unwrap()
    override suspend fun markRead(request: MarkReadRequest) = http.post<ApiEnvelope<Boolean>>("/messages/read", jsonBody(request)).unwrap()
    override suspend fun delete(id: String) = http.delete<ApiEnvelope<Boolean>>("/messages/$id").unwrap()
    override suspend fun prefs() = http.get<ApiEnvelope<NotificationPrefs>>("/notification/prefs").unwrap()
    override suspend fun savePrefs(prefs: NotificationPrefs) = http.put<ApiEnvelope<Boolean>>("/notification/prefs", jsonBody(prefs)).unwrap()
}
