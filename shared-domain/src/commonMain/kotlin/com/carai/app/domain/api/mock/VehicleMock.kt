package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.vehicle.BindVehicleRequest
import com.carai.app.domain.vehicle.ChargeSettings
import com.carai.app.domain.vehicle.CommandRecord
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.domain.vehicle.CommandTicket
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.ControlRequest
import com.carai.app.domain.vehicle.Destination
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.domain.vehicle.UpdateVehicleRequest
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleStatus

/** 其它模拟接口要用的车辆数据 */
internal interface MockCars {
    val vehicles: MutableList<Vehicle>
    /** 执行一条指令，返回失败原因，成功时为空 */
    fun execute(vin: String, request: ControlRequest, by: String): String
}

/** 车辆：内存中保存车库与车况，指令第 2 次查询时执行成功并改变车况。返回 [MockCars]，给授权、场景接口共用 */
internal fun MockHttpEngine.installVehicle(clock: AppClock): MockCars {
    val garage = mutableListOf(
        Vehicle("LCARA100000000001", "我的座驾", "CarAI S1 长续航版", "粤B12345", features = (VehicleAbility.entries.map { it.id } + VehicleFeature.entries.map { it.id }), softwareVersion = "3.1.0"),
    )
    val status = HashMap<String, VehicleStatus>()
    val charge = HashMap<String, ChargeSettings>()
    val pending = HashMap<String, Pair<ControlRequest, Int>>()
    var seq = 0
    val now = clock.nowMillis()
    // 历史记录只属于默认车辆；之后下发的指令也记在这里
    val records = hashMapOf(
        garage.first().vin to listOf(
            CommandRecord("h1", ControlCommand.LOCK, CommandState.SUCCESS, "我 · 手机", createdAtMillis = now - 2 * HOUR),
            CommandRecord("h2", ControlCommand.AC_ON, CommandState.SUCCESS, "我 · 助手", createdAtMillis = now - 3 * HOUR),
            CommandRecord("h3", ControlCommand.TRUNK_OPEN, CommandState.FAILED, "我 · 手机", "车辆行驶中，无法打开后备箱", now - 26 * HOUR),
            CommandRecord("h4", ControlCommand.UNLOCK, CommandState.SUCCESS, "我 · 平板", createdAtMillis = now - 27 * HOUR),
        ),
    )

    fun statusOf(vin: String) = status.getOrPut(vin) {
        VehicleStatus(
            vin = vin, batteryPercent = 72, rangeKm = 486.0, odometerKm = 12_890.0, cabinCelsius = 31.0,
            tires = listOf(TirePressure("左前", 251), TirePressure("右前", 249), TirePressure("左后", 248), TirePressure("右后", 212, normal = false)),
            latitude = 22.5405, longitude = 113.9345, address = "深圳市南山区科技园地下停车场 B2",
        ).let { if (vin == garage.first().vin) it else it.copy(batteryPercent = 41, rangeKm = 228.0, charging = true, chargeMinutesLeft = 95) } // 其它车正在充电
    }.copy(updatedAtMillis = clock.nowMillis(), reported = StatusPart.entries.associate { it.id to clock.nowMillis() })

    route(HttpMethod.GET, "/vehicles") { req -> req.authed { ok(garage.toList()) } }
    route(HttpMethod.POST, "/vehicles") { req ->
        req.authed {
            val vin = req.body<BindVehicleRequest>().vin
            if (garage.any { it.vin == vin }) fail(40901, "该车辆已绑定")
            else ok(Vehicle(vin, "新车 ${vin.takeLast(4)}", "CarAI X1", features = BASIC_FEATURES, upgrades = mapOf(VehicleFeature.CAMP_MODE.id to "3.2.0"), softwareVersion = "3.1.0").also { garage += it })
        }
    }
    route(HttpMethod.PUT, "/vehicles/{vin}") { req ->
        req.authed {
            val i = garage.indexOfFirst { it.vin == req.path("vin") }
            val r = req.body<UpdateVehicleRequest>()
            if (i < 0) fail(40401, "车辆不存在或已解绑")
            else ok(garage[i].copy(name = r.name ?: garage[i].name, plate = r.plate ?: garage[i].plate).also { garage[i] = it })
        }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}") { req -> req.authed { ok(garage.removeAll { it.vin == req.path("vin") }) } }
    route(HttpMethod.GET, "/vehicles/{vin}/status") { req -> req.authed { ok(statusOf(req.path("vin"))) } }
    route(HttpMethod.POST, "/vehicles/{vin}/destinations") { req -> req.authed { if (req.body<Destination>().name.isBlank()) fail(40001, "缺少目的地名称") else ok(true) } }
    route(HttpMethod.GET, "/vehicles/{vin}/charge-settings") { req -> req.authed { ok(charge[req.path("vin")] ?: ChargeSettings()) } }
    route(HttpMethod.PUT, "/vehicles/{vin}/charge-settings") { req ->
        req.authed { ok(req.body<ChargeSettings>().also { charge[req.path("vin")] = it }) }
    }
    route(HttpMethod.POST, "/vehicles/{vin}/commands") { req ->
        req.authed {
            val id = req.header(IDEMPOTENCY_KEY_HEADER) ?: "cmd_${++seq}"
            // 重复收到同一条，不再执行一次
            if (id in pending) return@authed ok(CommandTicket(id))
            val r = req.body<ControlRequest>()
            pending[id] = r to 0
            val vin = req.path("vin")
            records[vin] = listOf(CommandRecord(id, r.command, operator = "我 · 手机", createdAtMillis = clock.nowMillis())) + records[vin].orEmpty()
            ok(CommandTicket(id))
        }
    }
    route(HttpMethod.GET, "/vehicles/{vin}/commands") { req -> req.authed { ok(records[req.path("vin")].orEmpty().pageOf(req)) } }
    route(HttpMethod.GET, "/vehicles/{vin}/commands/{id}") { req ->
        req.authed {
            val id = req.path("id")
            val vin = req.path("vin")
            val (command, queried) = pending[id] ?: return@authed fail(40401, "指令不存在")
            pending[id] = command to queried + 1
            if (queried < 1) return@authed ok(CommandTicket(id))
            status[vin] = statusOf(vin).apply(command)
            records[vin] = records[vin].orEmpty().map { if (it.id == id) it.copy(state = CommandState.SUCCESS) else it }
            ok(CommandTicket(id, CommandState.SUCCESS))
        }
    }
    return object : MockCars {
        override val vehicles = garage
        override fun execute(vin: String, request: ControlRequest, by: String): String {
            status[vin] = statusOf(vin).apply(request)
            records[vin] = listOf(CommandRecord("cmd_${++seq}", request.command, CommandState.SUCCESS, "我 · $by", createdAtMillis = clock.nowMillis())) + records[vin].orEmpty()
            return ""
        }
    }
}

private const val HOUR = 3_600_000L

/** 低配车型：没有电动后备箱、座椅加热、宠物模式 */
internal val BASIC_FEATURES = (VehicleAbility.entries - VehicleAbility.TRUNK_CLOSE - VehicleAbility.NEAR_CONTROL).map { it.id } + VehicleFeature.DEFROST.id + VehicleFeature.SENTRY.id

private fun VehicleStatus.apply(r: ControlRequest): VehicleStatus = when (r.command) {
    ControlCommand.LOCK -> copy(locked = true)
    ControlCommand.UNLOCK -> copy(locked = false)
    ControlCommand.AC_ON -> copy(acOn = true, acTargetCelsius = r.temperature ?: acTargetCelsius)
    // 宠物、露营模式靠空调维持，关空调就一起退出
    ControlCommand.AC_OFF -> copy(acOn = false, active = active - CLIMATE_MODES)
    ControlCommand.WINDOW_OPEN -> copy(windowsOpen = true)
    ControlCommand.WINDOW_CLOSE -> copy(windowsOpen = false)
    ControlCommand.TRUNK_OPEN -> copy(trunkOpen = true)
    ControlCommand.TRUNK_CLOSE -> copy(trunkOpen = false)
    ControlCommand.FIND -> this
    else -> VehicleFeature.of(r.command)?.let { toggle(it, it.on == r.command) } ?: this
}

private val CLIMATE_MODES = setOf(VehicleFeature.PET_MODE.id, VehicleFeature.CAMP_MODE.id)

private fun VehicleStatus.toggle(f: VehicleFeature, on: Boolean): VehicleStatus {
    // 宠物、露营模式只能开一个，开着时空调保持运行
    val climate = f.id in CLIMATE_MODES
    val rest = if (climate) active - CLIMATE_MODES else active - f.id
    return copy(active = if (on) rest + f.id else rest, acOn = if (climate) on else acOn)
}
