package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.biometric.DeviceKeyErrors
import com.carai.app.core.biometric.FakeDeviceKeyService
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.verify.DeviceVerifyRequest
import com.carai.app.domain.verify.RegisterKeyRequest
import com.carai.app.domain.verify.RemoteVerifyRepository
import com.carai.app.domain.verify.SensitiveAction
import com.carai.app.domain.verify.SensitiveVerifier
import com.carai.app.domain.verify.Verification
import com.carai.app.domain.verify.VerifyRepository
import com.carai.app.domain.verify.VerifyTicket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VerifyTest {
    private val keys = FakeDeviceKeyService()
    private val graph = AppGraph(CoreGraph.forTest(deviceKeyService = keys), AppConfig()).also { it.sessionManager.login(Session("t", user = User("u1", "小李"))) }
    private val verifier = graph.verifier
    private val action = SensitiveAction.SHARE_VEHICLE

    private suspend fun started(): Verification = assertNotNull(verifier.start(action).getOrNull())
    private suspend fun enable() {
        val v = started()
        verifier.bySms(v, MockApi.MOCK_SMS_CODE)
        assertNull(verifier.enable(v).errorOrNull())
    }

    @Test
    fun smsWorksWithoutAnySetup() = runTest {
        val v = started()
        assertFalse(verifier.isEnabled)
        assertNull(verifier.sendSms(v).errorOrNull())
        assertNotNull(verifier.bySms(v, "000000").errorOrNull())
        val ticket = assertNotNull(verifier.bySms(v, MockApi.MOCK_SMS_CODE).getOrNull())
        assertEquals(mapOf(VerifyTicket.HEADER to ticket.value), ticket.headers)
        assertNotNull(verifier.bySms(v, MockApi.MOCK_SMS_CODE).errorOrNull(), "一次验证只能用一次")
    }

    @Test
    fun biometricSignsTheChallengeAndTheAction() = runTest {
        enable()
        assertTrue(verifier.isEnabled && verifier.enabled.first())
        val v = started()
        assertNotNull(verifier.byBiometric(action, v, "验证").getOrNull())
        assertEquals("${v.id}\nshare_vehicle\n${v.challenge}", keys.signed.single())
        assertEquals(SensitiveVerifier.signedText(action, v), keys.signed.single())
    }

    @Test
    fun enablingNeedsAFreshSmsVerification() = runTest {
        assertNotNull(verifier.enable(started()).errorOrNull())
        assertFalse(verifier.isEnabled)
        assertTrue(keys.keys.isEmpty(), "没开通成功不留密钥")
    }

    @Test
    fun cancellingKeepsItEnabledButALostKeyTurnsItOff() = runTest {
        enable()
        keys.error = "cancelled"
        assertIs<AppError.Cancelled>(verifier.byBiometric(action, started(), "验证").errorOrNull())
        assertTrue(verifier.isEnabled)
        keys.error = DeviceKeyErrors.KEY_LOST
        assertNotNull(verifier.byBiometric(action, started(), "验证").errorOrNull())
        assertFalse(verifier.isEnabled, "换了指纹，要重新开通")
    }

    @Test
    fun eachAccountEnablesSeparately() = runTest {
        enable()
        graph.sessionManager.login(Session("t2", user = User("u2", "小王")))
        assertFalse(verifier.isEnabled)
        graph.sessionManager.login(Session("t", user = User("u1", "小李")))
        assertTrue(verifier.isEnabled)
        verifier.disable()
        assertFalse(verifier.isEnabled || keys.keys.isNotEmpty())
    }

    @Test
    fun repositorySendsWhatTheBackendNeeds() = runTest {
        val bodies = mutableMapOf<String, String>()
        val engine = MockHttpEngine()
        fun reply(path: String, data: String) = engine.on(HttpMethod.POST, path) { req -> bodies[path] = req.body?.decodeToString().orEmpty(); MockHttpEngine.json(200, """{"code":0,"data":$data}""") }
        reply("/verifications/v1/device/verify", """{"value":"t","expiresInSeconds":60}""")
        reply("/device-keys", """{"keyId":"k1"}""")
        reply("/verifications", """{"id":"v1","challenge":"c"}""") // 按路径包含匹配，短的放最后
        val verifyRepository: VerifyRepository = RemoteVerifyRepository(CoreGraph.forTest(httpEngine = engine).httpClient(HttpConfig("https://a.com")))
        assertEquals(Verification("v1", "c"), verifyRepository.start(SensitiveAction.PAY).getOrNull())
        assertEquals(VerifyTicket("t", 60), verifyRepository.verifyDevice("v1", DeviceVerifyRequest("k1", "sig")).getOrNull())
        assertEquals("k1", verifyRepository.registerKey(RegisterKeyRequest("v1", "pub", "手机")).getOrNull()?.keyId)
        assertEquals("""{"action":"pay"}""", bodies["/verifications"])
        assertEquals("""{"keyId":"k1","signature":"sig"}""", bodies["/verifications/v1/device/verify"])
    }
}
