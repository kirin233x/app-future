package com.carai.app.domain.api

import com.carai.app.core.json.AppJson
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.auth.LoginRequest
import com.carai.app.domain.auth.RemoteAuthRepository.Api
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 后端未就绪时的本地 Mock 接口（AppConfig.useMockApi = true 时生效）。
 * 新增接口：在这里 `on(...)` 一条路由即可，业务代码无需改动；后端就绪后把 useMockApi 关掉。
 */
object MockApi {
    const val MOCK_SMS_CODE = "123456"

    fun install(engine: MockHttpEngine): MockHttpEngine = engine.apply {
        on(HttpMethod.POST, Api.SMS_CODE) { ok("null") }
        on(HttpMethod.POST, Api.LOGIN) { req ->
            val body = AppJson.decodeFromString(LoginRequest.serializer(), req.body!!.decodeToString())
            if (body.code != MOCK_SMS_CODE) {
                MockHttpEngine.json(200, """{"code":40001,"message":"验证码错误（Mock 验证码 $MOCK_SMS_CODE）"}""")
            } else {
                ok("""{"token":"mock-token-${body.phone.takeLast(4)}","refreshToken":"r","expiresIn":604800,"user":{"id":"u_${body.phone.takeLast(4)}","nickname":"车主${body.phone.takeLast(4)}","phone":"${body.phone}"}}""")
            }
        }
        on(HttpMethod.GET, Api.PROFILE) { req ->
            val auth = req.headers["Authorization"]
            if (auth == null) MockHttpEngine.json(401, "{}")
            else ok("""{"id":"u_me","nickname":"车主","phone":""}""")
        }
        on(HttpMethod.GET, "/app/echo") { req ->
            ok(AppJson.encodeToString(JsonObject.serializer(), JsonObject(mapOf("url" to JsonPrimitive(req.url)))))
        }
    }

    private fun ok(data: String) = MockHttpEngine.json(200, """{"code":0,"message":"ok","data":$data}""")
}
