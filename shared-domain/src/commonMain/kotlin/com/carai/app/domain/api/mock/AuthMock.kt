package com.carai.app.domain.api.mock

import com.carai.app.core.json.AppJson
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.util.Ids
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.web.WebTicket
import com.carai.app.domain.auth.LoginRequest
import com.carai.app.domain.auth.LoginResponse
import com.carai.app.domain.auth.RefreshRequest
import com.carai.app.domain.auth.RefreshResponse
import com.carai.app.domain.auth.RemoteAuthRepository.Api
import com.carai.app.domain.session.User
import com.carai.app.domain.verify.VerifyTicket
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 登录 / 用户 */
internal fun MockHttpEngine.installAuth() {
    route(HttpMethod.POST, Api.SMS_CODE) { ok(true) }
    route(HttpMethod.POST, Api.LOGIN) { req ->
        val body = req.body<LoginRequest>()
        val tail = body.phone.takeLast(4)
        if (body.code != MockApi.MOCK_SMS_CODE) fail(40001, "验证码错误（Mock 验证码 ${MockApi.MOCK_SMS_CODE}）")
        else ok(LoginResponse("mock-token-$tail", "mock-refresh-$tail", 7_200, User("u_$tail", "车主$tail", body.phone), refreshExpiresIn = 604_800))
    }
    route(HttpMethod.POST, Api.REFRESH) { req ->
        val token = req.body<RefreshRequest>().refreshToken
        if (!token.startsWith("mock-refresh-")) fail(40101, "登录已过期") else ok(RefreshResponse("mock-token-${Ids.short()}", token, 7_200, 604_800))
    }
    route(HttpMethod.POST, Api.DELETE_ACCOUNT) { req ->
        req.authed { if (req.header(VerifyTicket.HEADER).orEmpty().startsWith("ticket-")) ok(true) else fail(40302, "请先验证身份") }
    }
    route(HttpMethod.GET, Api.PROFILE) { req -> req.authed { ok(User("u_me", "车主")) } }
    route(HttpMethod.GET, "/app/echo") { req ->
        MockHttpEngine.json(200, """{"code":0,"message":"ok","data":${AppJson.encodeToString(JsonObject.serializer(), JsonObject(mapOf("url" to JsonPrimitive(req.raw.url))))}}""")
    }

    route(HttpMethod.POST, "/auth/web-ticket") { req -> req.authed { ok(WebTicket("ticket-demo", 60)) } }
}
