package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.ota.AutoInstallRequest
import com.carai.app.domain.ota.InstallRequest
import com.carai.app.domain.ota.SoftwareUpdate
import com.carai.app.domain.ota.UpdateState
import com.carai.app.domain.ota.VehicleSoftware

private const val STEP = 0.25

/** 车辆系统升级：默认车辆有新版本，每查询一次前进四分之一；其它车已是最新 */
internal fun MockHttpEngine.installSoftware(clock: AppClock, cars: MockCars) {
    val state = HashMap<String, VehicleSoftware>()
    fun of(vin: String) = state.getOrPut(vin) {
        VehicleSoftware(
            "3.1.0", clock.nowMillis() - 40 * 86_400_000L,
            update = if (vin != cars.vehicles.first().vin) null else SoftwareUpdate(
                "3.2.0", listOf("自动泊车支持斜列车位和断头路车位", "座椅加热可以按体感温度自动调节", "优化低温环境下的充电速度", "修复部分蓝牙耳机断开后不能自动重连的问题"), sizeMb = 2_360, installMinutes = 35,
            ),
        )
    }
    fun change(vin: String, block: (SoftwareUpdate) -> SoftwareUpdate) = of(vin).let { s -> s.copy(update = s.update?.let(block)) }.also { state[vin] = it }

    route(HttpMethod.GET, "/vehicles/{vin}/software") { req ->
        req.authed {
            val vin = req.path("vin")
            val now = of(vin)
            val u = now.update ?: return@authed ok(now)
            if (!u.state.busy) return@authed ok(now)
            val progress = u.progress + STEP
            when {
                progress < 1 -> change(vin) { it.copy(progress = progress) }
                u.state == UpdateState.DOWNLOADING -> change(vin) { it.copy(state = UpdateState.READY, progress = 0.0) }
                else -> {
                    state[vin] = now.copy(version = u.version, installedAtMillis = clock.nowMillis(), update = null)
                    // 新版本带来的功能
                    val i = cars.vehicles.indexOfFirst { it.vin == vin }
                    cars.vehicles[i] = cars.vehicles[i].let { v -> v.copy(softwareVersion = u.version, features = v.features + v.upgrades.keys, upgrades = emptyMap()) }
                }
            }
            ok(of(vin))
        }
    }
    route(HttpMethod.POST, "/vehicles/{vin}/software/download") { req -> req.authed { ok(change(req.path("vin")) { it.copy(state = UpdateState.DOWNLOADING, progress = 0.0, message = "") }) } }
    route(HttpMethod.POST, "/vehicles/{vin}/software/install") { req ->
        req.authed {
            val r = req.body<InstallRequest>()
            val update = of(req.path("vin")).update
            if (update?.version != r.version || update.state == UpdateState.AVAILABLE || update.state.busy) return@authed fail(40901, "升级包还没准备好，请刷新后再试")
            ok(change(req.path("vin")) { if (r.atMillis == 0L) it.copy(state = UpdateState.INSTALLING, progress = 0.0) else it.copy(state = UpdateState.SCHEDULED, scheduledAtMillis = r.atMillis) })
        }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}/software/schedule") { req -> req.authed { ok(change(req.path("vin")) { it.copy(state = UpdateState.READY, scheduledAtMillis = 0) }) } }
    route(HttpMethod.PUT, "/vehicles/{vin}/software/auto-install") { req ->
        req.authed { ok(of(req.path("vin")).copy(autoInstall = req.body<AutoInstallRequest>().enabled).also { state[req.path("vin")] = it }) }
    }
}
