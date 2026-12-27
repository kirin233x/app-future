package com.carai.app.domain

import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.scene.Scene
import com.carai.app.domain.scene.SceneAction
import com.carai.app.domain.scene.SceneRun
import com.carai.app.domain.scene.SceneSchedule
import com.carai.app.domain.scene.SceneTemplates
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.isCommandUnknown
import com.carai.app.domain.vehicle.isOn
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneTest {
    private val warm = Scene(name = "热车", actions = listOf(SceneAction(ControlCommand.AC_ON, 26.0), SceneAction(ControlCommand.SEAT_HEAT_ON)))

    @Test
    fun runsEveryStepAndUpdatesStatus() = runTest {
        val g = ownerGraph()
        val scene = g.car.scenes.save(warm.copy(name = " 热车 ")).getOrNull()!!
        assertEquals("热车", scene.name)
        val progress = mutableListOf<Int>()
        val run = g.car.scenes.run(scene) { r: SceneRun -> progress += r.doneCount }.getOrNull()!!
        assertTrue(run.finished && run.failed.isEmpty())
        assertEquals(listOf(0, 1, 2), progress)
        val status = g.vehicles.status.value!!
        assertTrue(status.acOn && status.isOn(VehicleFeature.SEAT_HEAT))
        assertEquals(26.0, status.acTargetCelsius)
        assertEquals("我 · 场景", g.vehicles.commandRecords(null, 20).getOrNull()!!.items.first().operator)

        assertEquals("热车 2", g.car.scenes.save(scene.copy(name = "热车 2")).getOrNull()!!.name)
        g.car.scenes.delete(scene.id)
        assertTrue(g.car.scenes.mine().getOrNull()!!.none { it.id == scene.id })
        assertTrue(g.car.scenes.run(scene).errorOrNull() != null)
    }

    @Test
    fun scenesBelongToOneVehicle() = runTest {
        val g = ownerGraph()
        val vin = g.vehicles.garage.value.current!!.vin
        val saved = g.car.sceneRepository.save(vin, warm).getOrNull()!!
        assertTrue(g.car.sceneRepository.scenes(vin).getOrNull()!!.any { it == saved })
        g.vehicles.bind("LCARA100000000009")
        assertTrue(g.car.scenes.mine().getOrNull()!!.isEmpty())
    }

    @Test
    fun invalidScenesAreRejected() = runTest {
        val g = ownerGraph()
        suspend fun reject(s: Scene) = assertIs<AppError.Validation>(g.car.scenes.save(s).errorOrNull(), s.name)
        reject(warm.copy(name = " "))
        reject(warm.copy(actions = emptyList()))
        reject(warm.copy(schedule = SceneSchedule(days = emptyList())))
        // 没有人在场确认，不能定时解锁
        val risky = warm.copy(actions = listOf(SceneAction(ControlCommand.UNLOCK)))
        reject(risky.copy(schedule = SceneSchedule()))
        assertEquals(1, g.car.scenes.save(risky).getOrNull()!!.warnings.size)

        g.vehicles.bind("LCARA100000000009")
        reject(warm)
        val templates = SceneTemplates.forVehicle(g.vehicles.garage.value.current!!, emptyList())
        assertTrue(templates.all { it.error(g.vehicles.garage.value.current!!) == null }, "推荐场景要能直接保存")
    }

    @Test
    fun nextRunSkipsOtherDays() {
        // 2026-12-25 是周五
        val friday = LocalDateTime(2026, 12, 25, 8, 0)
        val s = SceneSchedule(minute = 7 * 60 + 30)
        assertEquals(LocalDateTime(2026, 12, 28, 7, 30), s.next(friday))
        assertEquals(LocalDateTime(2026, 12, 25, 9, 0), s.copy(minute = 9 * 60).next(friday))
        assertEquals(LocalDateTime(2027, 1, 1, 7, 30), s.copy(days = listOf(5)).next(friday), "今天已经过了，等下周五")
        assertNull(s.copy(enabled = false).next(friday))
        assertEquals(listOf("周一到周五", "周末", "每天", "周一、三"), listOf(SceneSchedule.WORKDAYS, listOf(7, 6), SceneSchedule.EVERY_DAY, listOf(1, 3)).map { s.copy(days = it).daysText })
    }

    @Test
    fun assistantRunsSafeScenesOnly() = runTest {
        val g = ownerGraph()
        g.car.scenes.save(warm)
        g.car.scenes.save(Scene(name = "搬东西", actions = listOf(SceneAction(ControlCommand.TRUNK_OPEN))))
        val f = g.assistant["scene_run"]!!
        suspend fun say(name: String) = f.execute(FunctionCall(f.name, mapOf("name" to name)))
        assertEquals("热车", g.assistant.matchPattern("执行热车场景")?.arg("name"))
        assertTrue("已执行" in assertIs<AssistantReply.Text>(say("热车")).text)
        assertIs<AssistantReply.Open>(say("搬东西"), "要确认的操作不能由助手直接执行")
        assertTrue(!g.vehicles.refreshStatus().getOrNull()!!.trunkOpen)
        assertTrue(assertIs<AssistantReply.Text>(say("洗车")).suggestions.isNotEmpty())
    }

    /** 等结果时断了几秒网：场景还在执行，不能说失败，用户再点一次车就会执行两遍 */
    @Test
    fun losingTheNetworkWhileWaitingIsNotAFailure() = runTest {
        val backend = FaultyBackend()
        val g = ownerGraph(backend)
        val scene = g.car.scenes.save(warm).getOrNull()!!
        backend.fail("scene-runs", times = 6)
        assertTrue(g.car.scenes.run(scene).getOrNull()!!.finished)

        backend.fail("scene-runs")
        assertTrue(g.car.scenes.run(scene).errorOrNull()!!.isCommandUnknown, "一直查不到：不知道有没有执行")
    }

    /** 服务端已经开始执行，回复丢了 */
    @Test
    fun losingTheReplyIsUnknown() = runTest {
        val backend = FaultyBackend()
        val g = ownerGraph(backend)
        val scene = g.car.scenes.save(warm).getOrNull()!!
        val stop = backend.loseReply("/runs")
        assertTrue(g.car.scenes.run(scene).errorOrNull()!!.isCommandUnknown)
        stop()
        // 明确拒绝的仍然是失败
        g.car.scenes.delete(scene.id)
        val rejected = g.car.scenes.run(scene).errorOrNull()!!
        assertTrue(!rejected.isCommandUnknown && rejected.userMessage.isNotEmpty())
    }
}
