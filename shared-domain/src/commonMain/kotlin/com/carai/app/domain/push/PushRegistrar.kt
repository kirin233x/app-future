package com.carai.app.domain.push

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.notify.Notifications
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

@Serializable
data class PushBindRequest(val provider: String, val token: String)

/**
 * 把设备推送令牌登记到服务端。登录、登出、换账号、令牌更换都会重新登记：
 * 服务端以请求里的登录态决定令牌归谁，登出后登记为游客，避免上一个账号的车辆通知发到这台设备。
 */
class PushRegistrar(private val notifications: Notifications, private val sessions: SessionManager, private val http: HttpClient) {
    /** 用户同意隐私协议后调用一次，一直运行到协程取消。没接推送 SDK 时不会有令牌，什么也不做 */
    suspend fun run() {
        notifications.refreshToken()
        combine(notifications.token.filterNotNull(), sessions.state.map { it?.user?.id }) { t, uid -> t to uid }
            .distinctUntilChanged()
            .collect { (t, _) -> bind(PushBindRequest(t.provider, t.token)) }
    }

    /** 失败不重试：下次启动或登录变化时会再登记 */
    private suspend fun bind(body: PushBindRequest): AppResult<Unit> =
        http.post<ApiEnvelope<Boolean>>("/push/bind", jsonBody(body)).unwrap().map { }
}
