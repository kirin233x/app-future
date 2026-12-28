package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.biometric.BiometricAvailability
import com.carai.app.core.biometric.BiometricOutcome
import com.carai.app.core.biometric.BiometricType
import com.carai.app.core.biometric.FakeBiometricService
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.ConfirmState
import com.carai.app.domain.ota.InstallPlan
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.scene.Scene
import com.carai.app.domain.scene.SceneAction
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.ShareRequest
import com.carai.app.domain.verify.Approval
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 控车、场景、安装车辆系统、授权用车：不管从哪里进来，用户确认的是什么，执行的就只能是什么 */
class ControlApprovalTest {
    private val clock = FixedClock(Instant.parse("2026-12-27T00:00:00Z"))
    private val biometric = FakeBiometricService()
    private val backend = MockApi.install(MockHttpEngine(), clock)

    /** 真正发出去的高风险操作：地址里带着车架号 */
    private val sent = mutableListOf<String>()
    private val risky = listOf("/commands", "/run", "/software/install", "/software/auto-install", "/shares")
    private val graph = AppGraph(
        CoreGraph.forTest(clock = clock, biometricService = biometric, httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = backend.execute(request).also {
                if (request.method != HttpMethod.GET && risky.any { it in request.url }) sent += request.url
            }
        }),
        AppConfig(useMockApi = false),
    ).apply { onAppStart(GuardPages("login", "agreement", "bind")) }
    private val vehicles get() = graph.vehicles
    private val current get() = vehicles.garage.value.current!!.vin

    private suspend fun signIn(user: String = "u1") {
        graph.sessionManager.login(Session("mock-token-$user", user = User(user, user)))
        graph.agreements.accept(Agreements.PRIVACY)
        graph.agreements.accept(Agreements.CAR_CONTROL)
        vehicles.refresh()
    }

    /** 换到另一辆车，返回换之前的那辆 */
    private suspend fun switchCar(): String = current.also {
        val another = "LCARA100000000009"
        if (vehicles.garage.value.vehicles.any { it.vin == another }) vehicles.select(another) else assertNotNull(vehicles.bind(another).getOrNull())
    }

    @Test
    fun riskyCommandsNeedApprovalFromAnyEntrance() = runTest {
        signIn()
        ControlCommand.entries.filter { it.warning != null && vehicles.garage.value.current!!.let { c -> vehicles.order(it).getOrNull()?.vin == c.vin } }.forEach { c ->
            assertIs<AppError.Validation>(vehicles.control(c).errorOrNull(), c.name)
            val other = graph.approver.approve(vehicles.order(ControlCommand.LOCK).getOrNull()!!, "").getOrNull()
            assertIs<AppError.Validation>(vehicles.control(c, approval = other).errorOrNull(), "${c.name}：同意的是别的指令")
        }
        assertTrue(sent.isEmpty(), "$sent")
        val order = vehicles.order(ControlCommand.UNLOCK).getOrNull()!!
        assertNotNull(vehicles.control(order, graph.approver.approve(order, "").getOrNull()).getOrNull())
        assertTrue(sent.single().endsWith("/vehicles/$current/commands"))
    }

    @Test
    fun approvalIsOnlyForWhatTheUserSaw() = runTest {
        signIn()
        val order = vehicles.order(ControlCommand.UNLOCK).getOrNull()!!
        val approval = graph.approver.approve(order, "").getOrNull()!!
        assertIs<AppError.Validation>(vehicles.control(order.copy(temperature = 30.0), approval).errorOrNull(), "改了参数")

        val old = switchCar()
        assertIs<AppError.Validation>(vehicles.control(order, approval).errorOrNull(), "换了车")
        assertIs<AppError.Validation>(vehicles.control(ControlCommand.UNLOCK, approval = approval).errorOrNull(), "换了车")
        vehicles.select(old)
        clock.advanceMillis(61_000)
        assertIs<AppError.Validation>(vehicles.control(order, approval).errorOrNull(), "过期")

        val again = graph.approver.approve(order, "").getOrNull()!!
        graph.sessionManager.logout(); signIn()
        assertIs<AppError.Validation>(vehicles.control(order, again).errorOrNull(), "同一账号重新登录过")
        assertTrue(sent.isEmpty(), "$sent")
    }

    @Test
    fun lowRiskCommandFollowsTheCarItWasPreparedFor() = runTest {
        signIn()
        val order = vehicles.order(ControlCommand.LOCK).getOrNull()!!
        switchCar()
        assertIs<AppError.Validation>(vehicles.control(order).errorOrNull())
        assertTrue(sent.isEmpty())
    }

    @Test
    fun failedOrCancelledVerificationGivesNoApproval() = runTest {
        for (code in listOf("cancelled", "failed", "locked", "error")) {
            biometric.outcome = BiometricOutcome(code)
            assertTrue(graph.approver.approve("x", "") is AppResult.Failure, code)
        }
        biometric.availability = BiometricAvailability(false, BiometricType.NONE, "not_enrolled")
        assertTrue(graph.approver.approve("x", "") is AppResult.Success, "没录入时，界面上的确认就是唯一一次确认")
    }

    private val AssistantSession.card get() = assertIs<AssistantMessage.Confirm>(messages.value.last())

    @Test
    fun assistantFollowsTheSameRule() = runTest {
        signIn()
        val s = graph.assistantSession()
        s.send("解锁车辆")
        biometric.outcome = BiometricOutcome("cancelled")
        s.confirm(s.card.id)
        assertEquals(ConfirmState.WAITING, s.card.state)
        biometric.outcome = BiometricOutcome("failed")
        s.confirm(s.card.id)
        assertEquals(ConfirmState.FAILED, s.card.state)
        assertTrue(sent.isEmpty())

        biometric.outcome = BiometricOutcome("ok")
        s.send("解锁车辆")
        val old = s.card.id
        switchCar()
        val asked = biometric.reasons.size
        s.confirm(old)
        assertTrue(s.messages.value.none { it is AssistantMessage.Confirm }, "换了车，旧的确认卡片整个收走")
        assertEquals(asked, biometric.reasons.size, "已经作废，不用再验证")
        assertTrue(sent.isEmpty(), "$sent")

        s.send("解锁车辆")
        s.confirm(s.card.id)
        assertEquals(ConfirmState.DONE, s.card.state)
        assertTrue(sent.single().endsWith("/vehicles/$current/commands"))
    }

    @Test
    fun assistantCardDiesWithTheLogin() = runTest {
        signIn()
        val s = graph.assistantSession()
        s.send("打开后备箱")
        val old = s.card.id
        graph.sessionManager.logout(); signIn("u2")
        s.confirm(old)
        assertTrue(s.messages.value.none { it is AssistantMessage.Confirm }, "换了账号，旧的确认卡片整个收走")
        assertTrue(sent.isEmpty())
    }

    @Test
    fun riskySceneNeedsApprovalForTheSameCar() = runTest {
        signIn()
        val scenes = graph.car.scenes
        val scene = scenes.save(Scene(name = "透气", actions = listOf(SceneAction(ControlCommand.WINDOW_OPEN)))).getOrNull()!!
        assertIs<AppError.Validation>(scenes.run(scene).errorOrNull())
        val order = scenes.order(scene).getOrNull()!!
        val approval = graph.approver.approve(order, "").getOrNull()!!
        val old = switchCar()
        assertIs<AppError.Validation>(scenes.run(order, approval).errorOrNull())
        assertTrue(sent.isEmpty(), "$sent")
        vehicles.select(old)
        assertTrue(scenes.order(scene).flatMap { scenes.run(it, approval) }.getOrNull()!!.failed.isEmpty())
        assertTrue(old in sent.single())
    }

    /** 换车、重新登录、过期后，[order] 都不能再执行；同意的是 [other] 也不行。最后换一份有效的，只发给原来那辆车 */
    private suspend fun <T : Any> onlyRunsWhatWasApproved(other: suspend () -> T, order: suspend () -> T, run: suspend (T, Approval) -> AppResult<*>) {
        suspend fun approve(o: T) = graph.approver.approve(o, "").getOrNull()!!
        suspend fun rejected(o: T, a: Approval, why: String) = assertIs<AppError.Validation>(run(o, a).errorOrNull(), why)
        val first = order()
        rejected(first, approve(other()), "同意的是别的内容")
        val old = switchCar()
        rejected(first, approve(first), "换了车")
        vehicles.select(old)
        val late = approve(first)
        clock.advanceMillis(61_000)
        rejected(first, late, "过期")
        val again = approve(first)
        graph.sessionManager.logout(); signIn(); vehicles.select(old)
        rejected(first, again, "同一账号重新登录过")
        assertTrue(sent.isEmpty(), "$sent")

        val now = order()
        assertNotNull(run(now, approve(now)).getOrNull())
        assertTrue(old in sent.single(), "$sent")
    }

    @Test
    fun softwareIsInstalledOnlyOnTheCarTheUserConfirmed() = runTest {
        signIn()
        val vin = current
        val software = graph.car.software
        val version = software.current().getOrNull()!!.update!!.version
        software.download(vin, version)
        repeat(4) { software.current() }
        onlyRunsWhatWasApproved(
            other = { software.order(vin, InstallPlan.Once(version, clock.nowMillis() + 3_600_000)).getOrNull()!! },
            order = { software.order(vin, InstallPlan.Once(version)).getOrNull()!! },
            run = software::install,
        )
        sent.clear()
        onlyRunsWhatWasApproved(
            other = { software.order(vin, InstallPlan.Once(version)).getOrNull()!! },
            order = { software.order(vin, InstallPlan.EveryNight).getOrNull()!! },
            run = software::install,
        )
        assertTrue(software.current().getOrNull()!!.autoInstall)
    }

    @Test
    fun carIsSharedOnlyAsTheUserConfirmed() = runTest {
        signIn()
        val vin = current
        val shares = graph.car.shares
        val request = ShareRequest("小李", "13800000001", listOf(SharePermission.CONTROL.id))
        onlyRunsWhatWasApproved(
            other = { shares.order(vin, "", request.copy(phone = "13800000002")).getOrNull()!! },
            order = { shares.order(vin, "", request).getOrNull()!! },
            run = shares::save,
        )
        sent.clear()
        val id = shares.list(vin).getOrNull()!!.first().id
        onlyRunsWhatWasApproved(
            other = { shares.order(vin, id, request).getOrNull()!! },
            order = { shares.order(vin, id, request.copy(permissions = SharePermission.entries.map { it.id })).getOrNull()!! },
            run = shares::save,
        )
    }

    /** 页面上还是换车之前的内容时，点哪个按钮都不能作用到新车上；参数里带来的车架号也不可信 */
    @Test
    fun ownerActionsAreOnlyForTheCurrentOwnCar() = runTest {
        signIn()
        val old = switchCar()
        val software = graph.car.software
        val shares = graph.car.shares
        for (vin in listOf(old, "LSOMEONEELSE00001", "")) {
            listOf(
                software.order(vin, InstallPlan.EveryNight), software.download(vin, "3.2.0"), software.cancelSchedule(vin), software.turnOffAutoInstall(vin),
                shares.order(vin, "", ShareRequest("小李", "13800000001", emptyList())), shares.revoke(vin, "s1"), shares.list(vin),
            ).forEachIndexed { i, r -> assertIs<AppError.Validation>(r.errorOrNull(), "$vin 第 $i 个") }
        }
        assertTrue(sent.isEmpty(), "$sent")
    }
}
