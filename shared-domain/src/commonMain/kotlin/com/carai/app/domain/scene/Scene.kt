package com.carai.app.domain.scene

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.util.Formats
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.supports
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** 场景里的一步。[command] 为 null 表示这个版本还不认识的操作；[temperature] 只用于打开空调 */
@Serializable
data class SceneAction(val command: ControlCommand? = null, val temperature: Double? = null) {
    val label: String
        get() = when {
            command == null -> tr("其他操作", "Other action")
            command == ControlCommand.AC_ON && temperature != null -> tr("空调 ${Formats.temperature(temperature)}", "Climate ${Formats.temperature(temperature)}")
            else -> command.label
        }
}

/** 定时执行：[days] 里的每一天（周一 = 1，周日 = 7）到 [minute]（一天中的第几分钟）时由车辆执行，手机不用开着 */
@Serializable
data class SceneSchedule(val enabled: Boolean = true, val minute: Int = 7 * 60 + 30, val days: List<Int> = WORKDAYS) {
    /** 下一次执行的时间；关着或没选日子时为 null */
    fun next(now: LocalDateTime): LocalDateTime? {
        if (!enabled) return null
        val time = LocalTime(minute / 60 % 24, minute % 60)
        return (0..7).map { now.date.plus(it, DateTimeUnit.DAY).atTime(time) }.firstOrNull { it > now && it.dayOfWeek.isoDayNumber in days }
    }

    val daysText: String
        get() = when (val d = days.distinct().sorted()) {
            EVERY_DAY -> tr("每天", "every day")
            WORKDAYS -> tr("周一到周五", "Mon to Fri")
            WEEKEND -> tr("周末", "weekends")
            else -> d.joinToString(tr("、", ", "), tr("周", "")) { DAY_NAMES.getOrElse(it - 1) { "" } }
        }

    companion object {
        val WORKDAYS = listOf(1, 2, 3, 4, 5)
        val WEEKEND = listOf(6, 7)
        val EVERY_DAY = WORKDAYS + WEEKEND
        val DAY_NAMES: List<String> get() = tr("一,二,三,四,五,六,日", "Mon,Tue,Wed,Thu,Fri,Sat,Sun").split(',')
    }
}

/** 用车场景：一组按顺序执行的操作，可以点一下执行，也可以定时。按车保存在服务端；[id] 为空表示还没保存 */
@Serializable
data class Scene(
    val id: String = "",
    val name: String = "",
    val actions: List<SceneAction> = emptyList(),
    val schedule: SceneSchedule? = null,
) {
    /** 执行前要让用户确认的提醒，没有就不用确认 */
    val warnings: List<String> get() = actions.mapNotNull { a -> a.command?.warning?.let { tr("${a.command.label}：$it", "${a.command.label}: $it") } }

    /** 不合格时的提示，合格时为 null */
    fun error(vehicle: Vehicle): String? = when {
        name.isBlank() -> tr("请给场景起个名字", "Name the scene")
        actions.isEmpty() -> tr("至少添加一个操作", "Add at least one action")
        actions.size > MAX_ACTIONS -> tr("最多 $MAX_ACTIONS 个操作", "Up to $MAX_ACTIONS actions")
        actions.any { a -> a.command?.let { !vehicle.supports(it) } ?: false } ->
            tr("这款车不支持「${actions.first { a -> a.command?.let { !vehicle.supports(it) } ?: false }.label}」", "This vehicle doesn't support “${actions.first { a -> a.command?.let { !vehicle.supports(it) } ?: false }.label}”")
        schedule != null && schedule.days.isEmpty() -> tr("请选择哪几天执行", "Choose which days to run")
        // 定时执行时没有人在手机前确认周围环境
        schedule != null && warnings.isNotEmpty() -> tr("定时场景里不能有「${actions.first { it.command?.warning != null }.label}」，需要有人确认周围安全", "A scheduled scene can't include “${actions.first { it.command?.warning != null }.label}”, because someone must check that the area is safe")
        else -> null
    }

    companion object {
        const val MAX_NAME = 12
        const val MAX_ACTIONS = 8

        /** 不能和 [command] 同时出现在一个场景里的指令：开和关只能留一个 */
        fun opposite(command: ControlCommand): ControlCommand? {
            VehicleFeature.of(command)?.let { return if (it.on == command) it.off else it.on }
            return PAIRS.firstNotNullOfOrNull { (a, b) -> if (command == a) b else if (command == b) a else null }
        }

        private val PAIRS = listOf(
            ControlCommand.LOCK to ControlCommand.UNLOCK, ControlCommand.AC_ON to ControlCommand.AC_OFF,
            ControlCommand.WINDOW_OPEN to ControlCommand.WINDOW_CLOSE, ControlCommand.TRUNK_OPEN to ControlCommand.TRUNK_CLOSE,
        )
    }
}

/** 一步的执行结果，[message] 是失败原因 */
@Serializable
data class SceneStep(val action: SceneAction, val state: CommandState = CommandState.PENDING, val message: String = "")

/** 一次执行。由服务端依次下发给车辆，关掉 App 也会继续；[finished] 之前要继续查询 */
@Serializable
data class SceneRun(val id: String, val steps: List<SceneStep> = emptyList(), val finished: Boolean = false) {
    val failed: List<SceneStep> get() = steps.filter { it.state == CommandState.FAILED }
    val doneCount: Int get() = steps.count { it.state != CommandState.PENDING }
}

interface SceneRepository {
    suspend fun scenes(vin: String): AppResult<List<Scene>>
    /** 新增或修改 */
    suspend fun save(vin: String, scene: Scene): AppResult<Scene>
    suspend fun delete(vin: String, id: String): AppResult<Unit>
    suspend fun run(vin: String, id: String): AppResult<SceneRun>
    suspend fun runResult(vin: String, runId: String): AppResult<SceneRun>
}

class RemoteSceneRepository(private val http: HttpClient) : SceneRepository {
    override suspend fun scenes(vin: String) = http.get<ApiEnvelope<List<Scene>>>("/vehicles/$vin/scenes").unwrap()
    override suspend fun save(vin: String, scene: Scene) =
        if (scene.id.isEmpty()) http.post<ApiEnvelope<Scene>>("/vehicles/$vin/scenes", jsonBody(scene)).unwrap()
        else http.put<ApiEnvelope<Scene>>("/vehicles/$vin/scenes/${scene.id}", jsonBody(scene)).unwrap()
    override suspend fun delete(vin: String, id: String) = http.delete<ApiEnvelope<Boolean>>("/vehicles/$vin/scenes/$id").unwrap().map { }
    override suspend fun run(vin: String, id: String) = http.post<ApiEnvelope<SceneRun>>("/vehicles/$vin/scenes/$id/runs").unwrap()
    override suspend fun runResult(vin: String, runId: String) = http.get<ApiEnvelope<SceneRun>>("/vehicles/$vin/scene-runs/$runId").unwrap()
}

/** 推荐场景：点一下加到「我的场景」，再按自己的习惯改 */
object SceneTemplates {
    private val all get() = listOf(
        Scene(name = tr("上班出发", "Leave for work"), actions = listOf(SceneAction(ControlCommand.AC_ON, 24.0), SceneAction(ControlCommand.SEAT_HEAT_ON)), schedule = SceneSchedule()),
        Scene(name = tr("离车检查", "Leaving the car"), actions = listOf(SceneAction(ControlCommand.WINDOW_CLOSE), SceneAction(ControlCommand.TRUNK_CLOSE), SceneAction(ControlCommand.AC_OFF), SceneAction(ControlCommand.LOCK), SceneAction(ControlCommand.SENTRY_ON))),
        Scene(name = tr("冬天热车", "Winter warm-up"), actions = listOf(SceneAction(ControlCommand.AC_ON, 26.0), SceneAction(ControlCommand.DEFROST_ON), SceneAction(ControlCommand.SEAT_HEAT_ON), SceneAction(ControlCommand.WHEEL_HEAT_ON))),
        Scene(name = tr("去快充", "Fast charging trip"), actions = listOf(SceneAction(ControlCommand.BATTERY_PREHEAT_ON))),
    )

    /** 去掉这款车不支持的操作；[mine] 里已有同名的不再推荐 */
    fun forVehicle(vehicle: Vehicle, mine: List<Scene>): List<Scene> = all
        .map { s -> s.copy(actions = s.actions.filter { it.command != null && vehicle.supports(it.command) }) }
        .filter { s -> s.actions.isNotEmpty() && mine.none { it.name == s.name } }
}
