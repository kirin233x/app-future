package com.carai.app.domain.web

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import kotlinx.serialization.Serializable

@Serializable
data class WebTicketRequest(val origin: String)

/** 一次性登录票据：只能在 [expiresInSeconds] 内、由申请时的域名兑换一次 */
@Serializable
data class WebTicket(val ticket: String, val expiresInSeconds: Int)

interface WebTicketRepository {
    suspend fun create(origin: String): AppResult<WebTicket>
}

class RemoteWebTicketRepository(private val http: HttpClient) : WebTicketRepository {
    override suspend fun create(origin: String) = http.post<ApiEnvelope<WebTicket>>("/auth/web-ticket", jsonBody(WebTicketRequest(origin))).unwrap()
}
