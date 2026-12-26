package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.util.Ids
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.verify.DeviceVerifyRequest
import com.carai.app.domain.verify.RegisterKeyRequest
import com.carai.app.domain.verify.RegisteredKey
import com.carai.app.domain.verify.SensitiveVerifier
import com.carai.app.domain.verify.SmsVerifyRequest
import com.carai.app.domain.verify.Verification
import com.carai.app.domain.verify.VerifyTicket

/** 敏感操作验证。Mock 不核对签名是否正确，真实后端必须用登记的公钥核对 */
internal fun MockHttpEngine.installVerify() {
    val pending = mutableSetOf<String>()
    val passed = mutableSetOf<String>()
    val keys = mutableSetOf<String>()

    route(HttpMethod.POST, "/verifications") { req ->
        req.authed { ok(Verification(Ids.short().also { pending += it }, Ids.uuid(), "138****0000")) }
    }
    route(HttpMethod.POST, "/verifications/{id}/sms") { req -> req.authed { ok(true) } }
    route(HttpMethod.POST, "/verifications/{id}/sms/verify") { req ->
        req.authed {
            val id = req.path("id")
            when {
                id !in pending -> fail(40901, "验证已过期，请重新开始")
                req.body<SmsVerifyRequest>().code != MockApi.MOCK_SMS_CODE -> fail(40001, "验证码错误（Mock 验证码 ${MockApi.MOCK_SMS_CODE}）")
                else -> { pending -= id; passed += id; ok(VerifyTicket("ticket-${Ids.short()}")) }
            }
        }
    }
    route(HttpMethod.POST, "/verifications/{id}/device/verify") { req ->
        req.authed {
            val id = req.path("id")
            val body = req.body<DeviceVerifyRequest>()
            when {
                body.keyId !in keys -> fail(SensitiveVerifier.KEY_REVOKED, "请重新开通指纹验证")
                id !in pending || body.signature.isBlank() -> fail(40901, "验证已过期，请重新开始")
                else -> { pending -= id; ok(VerifyTicket("ticket-${Ids.short()}")) }
            }
        }
    }
    route(HttpMethod.POST, "/device-keys") { req ->
        req.authed {
            if (!passed.remove(req.body<RegisterKeyRequest>().verificationId)) fail(40901, "请先用短信验证")
            else ok(RegisteredKey(Ids.short().also { keys += it }))
        }
    }
    route(HttpMethod.DELETE, "/device-keys/{id}") { req -> req.authed { keys -= req.path("id"); ok(true) } }
}
