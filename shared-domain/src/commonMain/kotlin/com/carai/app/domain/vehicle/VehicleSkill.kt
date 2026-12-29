package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.json.asString
import com.carai.app.core.json.path
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Formats
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.state
import com.carai.app.domain.assistant.text
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.genui.registry.Binding
import com.carai.app.domain.genui.registry.ComponentDef
import com.carai.app.domain.genui.registry.ModuleCard
import com.carai.app.domain.genui.registry.PropSpec
import com.carai.app.domain.genui.registry.PropType
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired
import com.carai.app.domain.verify.Approval
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** 助手的车辆功能：查车况、控车 */
class VehicleSkill(private val vehicles: VehicleManager, private val clock: AppClock) : AssistantSkill {
    override val id = "vehicle"
    override val group = SkillGroup.VEHICLE

    override val functions = listOf(
        AssistantFunction(
            name = "vehicle_status", title = "查看车况", risk = FunctionRisk.QUERY,
            description = "查询当前车辆的电量、续航、里程、胎压、车门车窗、空调、充电状态和异常告警",
            examples = listOf("我的车现在怎么样", "看看车况"),
            params = listOf(FunctionParam("about", "用户具体问的内容，多个用逗号隔开：${StatusTopic.entries.joinToString(" / ") { it.id }}；问整体情况就不填", find = StatusTopic::find)),
            requires = OWNER,
            output = QueryOutput(
                "车最近一次上报的情况；没有历史，不能解释以前的失败", "车辆", validMinutes = 5,
                fields = arrayOf(
                    number("battery_pct", "电量", "%", reported = "reported_energy", observed = "observed.energy", level = { if ((it.doubleOrNull ?: 100.0) < LOW_BATTERY) "warning" else "normal" }), number("range_km", "续航", "km", "还能开", "还能跑", reported = "reported_energy", observed = "observed.energy"),
                    number("odometer_km", "总里程", "km", reported = "reported_mileage", observed = "observed.mileage"), number("cabin_celsius", "车内温度", "℃", "车里", "车内", reported = "reported_climate", observed = "observed.climate"),
                    state("doors", "车门", "observed.doors", levels("已上锁")), state("windows", "车窗", "observed.doors", levels("已关闭")), state("trunk", "后备箱", "observed.doors", levels("已关闭")), state("ac", "空调", "observed.climate"), text("charging", "充电", "observed.energy"),
                    text("tires[].position", "轮位"), number("tires[].kpa", "胎压", "kPa", reported = "reported_tires", observed = "observed.tires", levelPath = "tires[].level"), text("tires[].level", "状态色"), text("alerts[]", "需要留意的情况", say = "%s", level = { "warning" }),
                    text("not_live[]", "不是刚上报的，不能当作现在的情况"),
                    text("reported_energy", "电量、续航不是刚上报时的上报时间"), text("reported_mileage", "总里程的"), text("reported_climate", "车内温度的"), text("reported_tires", "胎压的"),
                ),
                claims = STATE_CLAIMS, scope = emptyList(), doubts = ::doubts,
            ),
        ) { status(StatusTopic.parse(it.arg("about"))) },
        control("vehicle_unlock", ControlCommand.UNLOCK, "解锁车辆", "远程解锁车门", "解锁车辆", "解锁", "开锁", "开车门"),
        control("vehicle_lock", ControlCommand.LOCK, "锁车", "远程锁上车门", "锁车", "锁车门", "锁上车", "把车锁了", "把车锁上"),
        AssistantFunction(
            name = "ac_on", title = "打开空调", risk = FunctionRisk.LOW,
            description = "远程打开空调或调节温度",
            examples = listOf("打开空调"),
            params = listOf(FunctionParam("temperature", "目标温度，$MIN_TEMP 到 $MAX_TEMP 之间的数字，单位摄氏度；用户没说就不传", problem = ::temperatureProblem)),
            sayings = listOf("最低" to MIN_TEMP, "最高" to MAX_TEMP).flatMap { (w, t) ->
                listOf("空调调到$w", "空调开到$w", "把空调调到$w", "空调温度调到$w", "温度调到$w", "把温度调到$w").map { it to mapOf("temperature" to "$t") }
            }.toMap(),
            requires = OWNER, immediate = true, chain = listOf("打开空调", "开空调", "把空调打开", "把空调开了"),
        ) { call ->
            send(ControlCommand.AC_ON, call.arg("temperature")?.let(SpokenNumber::parse))
        },
        AssistantFunction(
            name = "ac_adjust", title = "调节空调温度", risk = FunctionRisk.LOW,
            description = "空调开着时，在现在的目标温度上调高或调低几度。说了具体温度用 ac_on",
            // 只说冷热时不知道人在不在车里，先问；「车里太热了」才直接调
            examples = listOf("调节空调温度", "调空调温度", "调温度") + HOT + COLD,
            params = listOf(degrees("down", "调低几度"), degrees("up", "调高几度")),
            patterns = listOf("down" to "低", "up" to "高").flatMap { (p, w) -> ADJUST.map { "$it$w{$p}度" } },
            sayings = listOf("down" to "低", "up" to "高").flatMap { (p, w) -> ADJUST.flatMap { listOf("$it${w}一点", "$it${w}点") }.map { it to mapOf(p to "1") } }.toMap() +
                IN_CAR.flatMap { car -> HOT.map { "$car$it" to mapOf("down" to "2") } + COLD.map { "$car$it" to mapOf("up" to "2") } },
            requires = OWNER, immediate = true,
        ) { call -> adjust((call.arg("up")?.let(SpokenNumber::parse) ?: 0.0) - (call.arg("down")?.let(SpokenNumber::parse) ?: 0.0)) },
        control("ac_off", ControlCommand.AC_OFF, "关闭空调", "远程关闭空调", "关闭空调", "关空调", "关掉空调", "把空调关了", "把空调关掉"),
        control("window_open", ControlCommand.WINDOW_OPEN, "打开车窗", "远程打开车窗通风", "打开车窗", "开窗", "开车窗"),
        control("window_close", ControlCommand.WINDOW_CLOSE, "关闭车窗", "远程关闭车窗", "关闭车窗", "关窗", "关车窗", "关上车窗", "把车窗关了", "把窗关了"),
        control("trunk_open", ControlCommand.TRUNK_OPEN, "打开后备箱", "远程打开后备箱", "打开后备箱", "开后备箱"),
        control("trunk_close", ControlCommand.TRUNK_CLOSE, "关闭后备箱", "远程关闭后备箱", "关闭后备箱", "关后备箱", "关上后备箱"),
        AssistantFunction(
            name = "find_car", title = "闪灯鸣笛寻车", risk = FunctionRisk.LOW, description = "让车辆闪灯鸣笛，帮用户找到车",
            examples = listOf("帮我找车"),
            // 「爱车」「我的车辆」也是页面名，问在哪是找车，不是找页面
            sayings = listOf("车", "我的车", "爱车", "我的爱车", "我的车辆").flatMap { c -> listOf("在哪", "在哪里", "在哪儿").map { c + it } }.associateWith { emptyMap() },
            requires = OWNER, immediate = true, chain = listOf("帮我找车"),
        ) { send(ControlCommand.FIND) },
    )

    /** 要确认的指令按 [ControlCommand.warning] 自动算高风险 */
    private fun control(name: String, command: ControlCommand, title: String, description: String, example: String, vararg short: String) =
        AssistantFunction(name, title, description, if (command.warning != null) FunctionRisk.HIGH else FunctionRisk.LOW, listOf(example), requires = OWNER, immediate = true, chain = listOf(example) + short, warning = command.warning, target = { vehicles.order(command) }) { send(command, approval = it.approval) }

    private suspend fun send(command: ControlCommand, temperature: Double? = null, approval: Approval? = null): AssistantReply {
        ready()?.let { return it }
        return when (val r = vehicles.control(command, temperature, approval)) {
            is AppResult.Failure -> commandFailed(command, r.error)
            is AppResult.Success -> AssistantReply.Text(
                if (command == ControlCommand.AC_ON && r.value.reportedAt(StatusPart.CLIMATE) != null) "空调已打开，目标 ${Formats.temperature(r.value.acTargetCelsius)}，车内现在 ${Formats.temperature(r.value.cabinCelsius)}"
                else "${i18nZh(command.textId)}成功",
                if (command == ControlCommand.AC_ON) listOf("调低一点", "调高一点", "关闭空调") else emptyList(),
            )
        }
    }

    private fun degrees(name: String, what: String) = FunctionParam(
        name, "$what，数字；调高和调低只传一个", isAnswer = { SpokenNumber.parse(it) != null },
        problem = { said -> if ((SpokenNumber.parse(said) ?: 0.0) in 0.5..MAX_ADJUST) null else "一次最多调 ${MAX_ADJUST.toInt()} 度" },
    )

    private suspend fun adjust(delta: Double): AssistantReply {
        ready()?.let { return it }
        // 先取最新车况：车里的人可能刚调过
        val status = when (val r = vehicles.refreshStatus()) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        if (status.freshness(StatusPart.CLIMATE, clock.nowMillis()) != Freshness.LIVE) return AssistantReply.Text("现在不确定空调是不是开着，可以直接说要多少度，比如「空调调到 24 度」")
        if (!status.acOn) return AssistantReply.Text("空调没有开，要先打开吗？", listOf("打开空调"))
        if (delta == 0.0) return AssistantReply.Text("空调现在是 ${Formats.temperature(status.acTargetCelsius)}，要调高还是调低？", listOf("调低一点", "调高一点"))
        val target = (status.acTargetCelsius + delta).coerceIn(MIN_TEMP.toDouble(), MAX_TEMP.toDouble())
        if (target == status.acTargetCelsius) return AssistantReply.Text("已经是能调到的${if (delta < 0) "最低" else "最高"}温度 ${Formats.temperature(target)}")
        return send(ControlCommand.AC_ON, target)
    }

    /** 助手可能在爱车页加载之前就被打开，先确保车库已加载；返回非 null 表示不能继续 */
    private suspend fun ready(): AssistantReply? {
        if (!vehicles.garage.value.loaded) (vehicles.refresh() as? AppResult.Failure)?.let { return AssistantReply.Failed(it.error.userMessage) }
        return if (vehicles.garage.value.current == null) AssistantReply.Open("bind_vehicle", "还没有绑定车辆，先绑定一台吧") else null
    }

    private suspend fun status(about: List<StatusTopic>): AssistantReply {
        ready()?.let { return it }
        return when (val r = vehicles.refreshStatus()) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> AssistantReply.Card(summary(r.value, about), DATA_KEY, r.value.toData(), if (about == listOf(StatusTopic.TIRES) && r.value.reportedAt(StatusPart.TIRES) != null && r.value.tires.isNotEmpty()) TIRE_CARD else cardOf(r.value))
        }
    }

    /** 问了具体的就先答那一样，再提醒别的异常 */
    private fun summary(s: VehicleStatus, about: List<StatusTopic>): String {
        val now = clock.nowMillis()
        if (about.isEmpty()) {
            s.alertTexts().firstOrNull()?.let { return "有一项需要留意：${it.second}" }
            // 有一块不是刚报的，就不能说「车况正常」
            val old = CHECKED.firstOrNull { s.freshness(it.part, now) != Freshness.LIVE }
            return if (old == null) "车况正常，电量 ${s.batteryPercent}%" else "没有发现异常，但不是所有车况都是最新的：${old.answer(s, now)}"
        }
        val other = s.alertTexts().firstOrNull { it.first !in about }?.let { "。另外要留意：${it.second}" }.orEmpty()
        return about.joinToString("；") { it.answer(s, now) } + other
    }

    /** 车况里每一项最近可能是什么时候变的：控制过（没有结果的也可能执行了），或爱车页已经拿到更新的 */
    private fun doubts(): Map<String, Long> = buildMap {
        fun later(path: String, at: Long) { this[path] = maxOf(this[path] ?: 0, at) }
        vehicles.status.value?.let { s -> PARTS.forEach { (part, paths) -> s.reportedAt(part)?.let { at -> paths.forEach { later(it, at) } } } }
        vehicles.traces().filter { it.result != CommandResult.FAILED && it.result != CommandResult.NOT_RECEIVED }.forEach { t -> CONTROLS.firstOrNull { t.command in it.first }?.second?.forEach { later(it, t.at) } }
    }

    /** 不含车架号、位置：这份数据可能会交给云端大模型 */
    private fun VehicleStatus.toData(): JsonObject = buildJsonObject {
        // 没报过的不给，过期的带上时间，大模型才不会当成现在的情况
        fun part(p: StatusPart, write: (note: String) -> Unit) = when (freshness(p, clock.nowMillis())) {
            Freshness.LIVE -> write("")
            Freshness.STALE -> write("（${StatusTopic.reportTime(this@toData, p)}）")
            Freshness.UNKNOWN -> Unit
        }
        put("doors", UNKNOWN)
        put("windows", UNKNOWN)
        put("trunk", UNKNOWN)
        put("ac", UNKNOWN)
        put("charging", UNKNOWN)
        part(StatusPart.ENERGY) { at ->
            put("battery_pct", batteryPercent)
            put("range_km", rangeKm)
            put("charging", (if (charging) "充电中，约 $chargeMinutesLeft 分钟充满" else "未充电") + at)
        }
        part(StatusPart.MILEAGE) { put("odometer_km", odometerKm) }
        part(StatusPart.CLIMATE) { at ->
            put("cabin_celsius", cabinCelsius)
            put("ac", (if (acOn) "运行中 ${Formats.temperature(acTargetCelsius)}" else "已关闭") + at)
        }
        part(StatusPart.DOORS) { at ->
            put("doors", (if (locked) "已上锁" else "未上锁") + at)
            put("windows", (if (windowsOpen) "已打开" else "已关闭") + at)
            put("trunk", (if (trunkOpen) "已打开" else "已关闭") + at)
        }
        part(StatusPart.TIRES) {
            putJsonArray("tires") {
                tires.forEach { t -> addJsonObject { put("position", t.position); put("kpa", t.kpa); put("level", if (t.normal) "normal" else "warning") } }
            }
        }
        putJsonArray("alerts") { alertTexts().forEach { add(it.second) } }
        // 只给手机判断哪份最新，没有登记成字段
        putJsonObject("observed") { StatusPart.entries.forEach { p -> reportedAt(p)?.let { put(p.id, it) } } }
        // 数字没法带上时间，单独给
        mapOf("energy" to StatusPart.ENERGY, "mileage" to StatusPart.MILEAGE, "climate" to StatusPart.CLIMATE, "tires" to StatusPart.TIRES).forEach { (name, p) ->
            part(p) { if (it.isNotEmpty()) put("reported_$name", "（${StatusTopic.reportTime(this@toData, p)} 上报）") }
        }
        putJsonArray("not_live") { StatusTopic.entries.filter { freshness(it.part, clock.nowMillis()) != Freshness.LIVE }.forEach { add(it.answer(this@toData, clock.nowMillis())) } }
    }

    /** 过期的也提醒，写明时间 */
    private fun VehicleStatus.alertTexts(): List<Pair<StatusTopic, String>> = alerts().flatMap { alert ->
        when (alert) {
            StatusAlert.TIRES -> tires.filterNot { it.normal }.map { StatusTopic.TIRES to "${it.position}轮胎压异常，${it.kpa} kPa" }
            StatusAlert.BATTERY -> listOf(StatusTopic.BATTERY to "电量偏低，建议尽快充电")
            StatusAlert.DOORS -> listOf(StatusTopic.DOORS to "车门没有上锁")
            StatusAlert.WINDOWS -> listOf(StatusTopic.WINDOWS to "车窗没有关")
            StatusAlert.TRUNK -> listOf(StatusTopic.TRUNK to "后备箱没有关")
        }
    }.map { (topic, text) -> if (freshness(topic.part, clock.nowMillis()) == Freshness.LIVE) topic to text else topic to "$text（${StatusTopic.reportTime(this, topic.part)} 上报）" }

    /** 有异常时把异常放最前面，并给出对应的处理按钮 */
    private fun cardOf(s: VehicleStatus): String {
        val topics = s.alertTexts().map { it.first }
        val alerts = topics.indices.take(MAX_ALERTS).joinToString("") { """{"type":"StatusBadge","props":{"level":"warning","text":"${ref("alerts[$it]")}"}},""" }
        val action = when {
            StatusTopic.DOORS in topics -> button("锁车", "vehicle_lock")
            StatusTopic.WINDOWS in topics -> button("关闭车窗", "window_close")
            StatusTopic.BATTERY in topics -> button("找充电站", "charging_search")
            StatusTopic.TIRES in topics -> button("预约检修", "booking_maintenance")
            else -> button("打开空调", "ac_on")
        }
        // 没报过电量就不画仪表，画出来是 0
        val gauges = if (s.reportedAt(StatusPart.ENERGY) == null) "" else """
              {"type":"Row","children":[
                {"type":"Gauge","props":{"label":"电量","value":"${ref("battery_pct")}","unit":"%","variant":"ring","level":"${if (StatusTopic.BATTERY in topics) "warning" else "normal"}"}},
                {"type":"Gauge","props":{"label":"续航","value":"${ref("range_km")}","unit":"km"}}]},"""
        return """
            {"type":"Column","children":[$alerts$gauges
              {"type":"List","children":[
                {"type":"ListItem","props":{"title":"车门","trailing":"${ref("doors")}","level":"${if (StatusTopic.DOORS in topics) "warning" else "normal"}"}},
                {"type":"ListItem","props":{"title":"车窗","trailing":"${ref("windows")}","level":"${if (StatusTopic.WINDOWS in topics) "warning" else "normal"}"}},
                {"type":"ListItem","props":{"title":"空调","trailing":"${ref("ac")}"}},
                {"type":"ListItem","props":{"title":"充电","trailing":"${ref("charging")}"}}]},
              $action
            ]}
        """.trimIndent()
    }

    private fun ref(path: String) = "\$ref:$DATA_KEY.$path"

    private fun button(label: String, tool: String) = """{"type":"Button","props":{"label":"$label","style":"secondary"},"action":{"tool":"$tool"}}"""

    private fun temperatureProblem(said: String): String? {
        val target = SpokenNumber.parse(said) ?: return "没听清要调到多少度，请说一个数字"
        return if (target in MIN_TEMP.toDouble()..MAX_TEMP.toDouble()) null else "空调只能调到 $MIN_TEMP 到 $MAX_TEMP 度"
    }

    private companion object {
        /** 与功能名一致，云端大模型按它引用数据 */
        const val DATA_KEY = "vehicle_status"
        const val TIRE_CARD = """{"type":"TireBoard","props":{"source":"${'$'}ref:$DATA_KEY.tires"}}"""
        const val MIN_TEMP = 16
        const val MAX_TEMP = 32
        const val MAX_ADJUST = 10.0
        val HOT = listOf("太热了", "好热", "好热啊", "有点热", "很热", "热死了", "温度太高了")
        val COLD = listOf("太冷了", "好冷", "好冷啊", "有点冷", "很冷", "冷死了", "温度太低了")
        val IN_CAR = listOf("车里", "车内", "车里面", "车上")
        /** 「（把）（空调 / 温度）（再）（调）低两度」 */
        val ADJUST = listOf("", "空调", "温度", "空调温度", "把空调", "把温度", "把空调温度").flatMap { what -> listOf("", "再", "调", "再调").map { what + it } }
        const val UNKNOWN = "未知"
        val PARTS = mapOf(
            StatusPart.ENERGY to listOf("battery_pct", "range_km", "charging"), StatusPart.DOORS to listOf("doors", "windows", "trunk"),
            StatusPart.CLIMATE to listOf("ac", "cabin_celsius"), StatusPart.TIRES to listOf("tires[].kpa"), StatusPart.MILEAGE to listOf("odometer_km"),
        )
        /** 控制什么会改变哪几项 */
        val CONTROLS = listOf(
            ControlCommand.LOCK.sameTarget to listOf("doors"), ControlCommand.WINDOW_OPEN.sameTarget to listOf("windows"),
            ControlCommand.TRUNK_OPEN.sameTarget to listOf("trunk"), ControlCommand.AC_ON.sameTarget to listOf("ac", "cabin_celsius"),
        )

        /** 车门、车窗、后备箱：只有 [safe] 是正常的，没报过也要提醒 */
        private fun levels(safe: String): (JsonPrimitive) -> String = { if (it.content.startsWith(safe)) "normal" else "warning" }

        private const val OPEN = "没有?关|未关|开着|[已经]开|打开了|已经?打开|开了|运行"
        private const val CLOSED = "没有?在?(?:打?开|运行)|未打?开|关好|关着|关上|关了|已经?关|关闭"

        /** 过期的带着时间，不等于这些字，就不能说成现在的状态 */
        private fun says(field: String, vararg values: String): (JsonObject) -> Boolean = { data -> data[field].asString().orEmpty().let { v -> "（" !in v && values.any(v::startsWith) } }

        private fun opens(field: String, vararg subjects: String) = Claim(field, subjects.toList(), CLOSED to says(field, "已关闭"), OPEN to says(field, "已打开", "运行中"), roots = "(?<!不)开|关(?!不)|敞|运行|启动|停")

        private val unlocked = says("doors", "未上锁")
        private val locked = says("doors", "已上锁")
        private fun low(d: JsonObject) = (d["battery_pct"] as? JsonPrimitive)?.doubleOrNull?.let { it < LOW_BATTERY }
        private fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty()
        private fun tires(d: JsonObject) = d.list("tires").map { it.path("level").asString() == "normal" }

        /** 回答里说到这些状态，要和车况一致 */
        val STATE_CLAIMS = listOf(
            Claim("doors", listOf("车门", "门锁", "中控锁", "(?<![洗停开汽换用骑火锁停行])车"), "没有?(?:上|落)?锁|未上?锁|没锁好|不安全|已.{0,2}[解开]锁|[解开]锁了" to unlocked, "锁好|上锁|落锁|锁着|锁上|(?<![解开])锁了" to locked, roots = "锁", words = listOf("车")),
            Claim("doors", listOf("已经", "已"), "[解开]锁" to unlocked, "上锁|锁好|落锁" to locked),
            Claim("doors", listOf("车门", "门锁"), "安全" to locked, roots = "(?<!不)开|关(?!不)|敞|安全|正常"),
            opens("windows", "车窗", "窗户", "天窗"), opens("trunk", "后备箱", "尾门"), opens("ac", "空调"),
            Claim("charging", listOf("充电"), "中" to says("charging", "充电中"), roots = "完成|满|停|断|结束"),
            Claim("charging", listOf("没在", "没有在", "没有", "没", "未"), "充电(?![桩站费量口记])" to says("charging", "未充电")),
            Claim("charging", listOf("正在", "(?<![没有正不现存])在"), "充电(?![桩站费量口记])" to says("charging", "充电中"), words = listOf("在")),
            Claim(
                "battery_pct", listOf("电量", "续航", "电池"), "不足|不够|[偏较很过]低|快没|见底" to { low(it) == true }, "充足|充裕|够用|足够|很?足|[偏较很]高" to { low(it) == false },
                roots = "足|够|低(?![于温压速])|没电|耗尽|满|亏",
            ),
            Claim("tires[].kpa", listOf("胎压", "轮胎"), "没有?(?:发现)?异常|无异常|正常|没问题|良好" to { d -> tires(d).let { it.isNotEmpty() && it.all { ok -> ok } } }, "异常|不足|[偏过较]低|[偏过较]高" to { d -> tires(d).any { !it } }, roots = "异常|正常(?![情范值])|低|高|漏|问题"),
            Claim(
                null, listOf("车况", "车辆", "车子", "爱车", "整车", "全车", "这辆车", "[你您我]的车"), "没有?(?:发现)?(?:任何)?(?:异常|问题)|无异常|正常(?![情范值行])|良好|安全(?![系带气性状距检提驾行起隐风])|健康|完好|放心" to ::fine,
                roots = "正常(?![情范值行])|良好|没问题|安全(?![系带气性状距检提驾行起隐风])|健康|完好|异常|故障",
                implied = "(?:一切|都|全部|整体|完全|很|非常|目前|现在)(?:正常|安全|良好|没问题)|可以放心|放心(?:开|走|离|出|驾|用|吧)|没有?(?:任何|什么|发现)?(?:异常|问题)", words = listOf("的车", "正常", "安全", "良好", "放心", "没有", "没问题", "没什么", "没发现"),
                instead = { d -> d.list("alerts").size.let { n -> if (n > 0) "有 $n 项需要留意" else if (d.list("not_live").isNotEmpty()) "（有的数据不是最新的，不能确定）" else null } },
            ),
        )

        /** 全部是刚上报的，也没有要留意的 */
        private fun fine(d: JsonObject) = d.list("alerts").isEmpty() && d.list("not_live").isEmpty()
        /** 说「车况正常」之前要看的 */
        val CHECKED = listOf(StatusTopic.BATTERY, StatusTopic.DOORS, StatusTopic.TIRES)
        const val MAX_ALERTS = 3
        val OWNER = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired)
    }
}

/** 没有等到结果的不能说「失败」：用户可能以为没执行，再说一遍 */
internal fun commandFailed(command: ControlCommand, error: AppError): AssistantReply = AssistantReply.Failed(
    if (error.isCommandUnknown) "还不确定${i18nZh(command.textId)}有没有成功：${error.userMessage}" else "${i18nZh(command.textId)}失败：${error.userMessage}",
)

/** 爱车模块给助手的卡片组件，界面在 ui 的 `car/VehicleCardViews.kt` */
internal val vehicleCards = listOf(
    ModuleCard(
        ComponentDef(
            name = "TireBoard", description = "俯视车身和四个轮胎的胎压，异常的标红。用户问胎压时用它。",
            props = listOf(PropSpec("source", PropType.STRING, "车况里的胎压列表，如 \"\$ref:vehicle_status_1.tires\"", required = true, binding = Binding.REF_ONLY)),
        ),
        example = """{"type":"TireBoard","props":{"source":"${'$'}ref:sample.tires"}}""",
    ),
)
