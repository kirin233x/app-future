package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.scene.Scene
import com.carai.app.domain.scene.SceneAction
import com.carai.app.domain.scene.SceneRun
import com.carai.app.domain.scene.SceneStep
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.ControlRequest

/** 用车场景：每查询一次执行一步，[cars] 负责改变车况并留下控车记录 */
internal fun MockHttpEngine.installScene(cars: MockCars) {
    val scenes = hashMapOf(
        cars.vehicles.first().vin to listOf(
            Scene("sc1", "到家", listOf(SceneAction(ControlCommand.WINDOW_CLOSE), SceneAction(ControlCommand.LOCK), SceneAction(ControlCommand.SENTRY_ON))),
        ),
    )
    val runs = HashMap<String, SceneRun>()
    var seq = 0

    route(HttpMethod.GET, "/vehicles/{vin}/scenes") { req -> req.authed { ok(scenes[req.path("vin")].orEmpty()) } }
    route(HttpMethod.POST, "/vehicles/{vin}/scenes") { req ->
        req.authed { ok(req.body<Scene>().copy(id = "sc_${++seq}").also { scenes[req.path("vin")] = scenes[req.path("vin")].orEmpty() + it }) }
    }
    route(HttpMethod.PUT, "/vehicles/{vin}/scenes/{id}") { req ->
        req.authed {
            val list = scenes[req.path("vin")].orEmpty()
            if (list.none { it.id == req.path("id") }) return@authed fail(40401, "场景已被删除")
            ok(req.body<Scene>().copy(id = req.path("id")).also { new -> scenes[req.path("vin")] = list.map { if (it.id == new.id) new else it } })
        }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}/scenes/{id}") { req ->
        req.authed { scenes[req.path("vin")] = scenes[req.path("vin")].orEmpty().filterNot { it.id == req.path("id") }; ok(true) }
    }
    route(HttpMethod.POST, "/vehicles/{vin}/scenes/{id}/runs") { req ->
        req.authed {
            val scene = scenes[req.path("vin")].orEmpty().firstOrNull { it.id == req.path("id") } ?: return@authed fail(40401, "场景已被删除")
            ok(SceneRun("run_${++seq}", scene.actions.map { SceneStep(it) }).also { runs[it.id] = it })
        }
    }
    route(HttpMethod.GET, "/vehicles/{vin}/scene-runs/{id}") { req ->
        req.authed {
            val run = runs[req.path("id")] ?: return@authed fail(40401, "执行记录不存在")
            val i = run.steps.indexOfFirst { it.state == CommandState.PENDING }
            val step = run.steps.getOrNull(i) ?: return@authed ok(run)
            val error = step.action.command?.let { cars.execute(req.path("vin"), ControlRequest(it, step.action.temperature), "场景") } ?: ""
            val done = step.copy(state = if (error.isEmpty()) CommandState.SUCCESS else CommandState.FAILED, message = error)
            val steps = run.steps.toMutableList().also { it[i] = done }
            ok(run.copy(steps = steps, finished = i == steps.lastIndex).also { runs[run.id] = it })
        }
    }
}
