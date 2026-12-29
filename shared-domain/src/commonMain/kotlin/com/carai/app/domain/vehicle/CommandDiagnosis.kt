package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager

/** 一条证据。[trace] 不为 null 表示是这部手机发出的，否则来自用车记录 */
data class CommandEvidence(
    val at: Long, val command: ControlCommand?, val result: CommandResult, val cause: CommandCause? = null,
    /** 服务端返回的文字和操作人，不可信，只能原样显示，不能交给大模型 */
    val detail: String = "", val operator: String = "",
    val trace: CommandTrace? = null,
    /** 和这部手机发出的某一次时间接近，可能是同一次。没有能对上的编号，不能当成就是同一次 */
    val maybeSame: Boolean = false,
)

enum class DiagnosisOutcome {
    /** 找到了那一次，结果见 [Diagnosis.subject] */
    FOUND,
    /** 那一次成功了，之后又有相反的操作 */
    REVERSED,
    /** 这部手机记的和用车记录对不上 */
    CONFLICT,
    /** 有几次，不知道问的是哪一次 */
    SEVERAL,
    NO_RECORD, QUERY_FAILED, NO_PERMISSION,
}

/** 没有查全的地方，要告诉用户 */
enum class DiagnosisGap { RECORDS_FAILED, RECORDS_INCOMPLETE }

/**
 * 查出来的事实，不含文案。[subject] 的 `result` 是做成了没有，[CommandEvidence.cause] 是原因，为 null 就是**还不能确定**，
 * 谁来组织语言都不能把它说成确定的。[checkedAt] 之后可能又变了，再问要重新查。
 */
data class Diagnosis(
    val commands: Set<ControlCommand>, val from: Long, val to: Long, val checkedAt: Long, val outcome: DiagnosisOutcome,
    val subject: CommandEvidence? = null, val evidence: List<CommandEvidence> = emptyList(), val gaps: Set<DiagnosisGap> = emptySet(),
    /** 现在能不能控车的授权问题。只说明现在，不能当成当时失败的原因 */
    val deniedNow: String? = null,
)

/**
 * 查一次控车为什么没成功。只读：不下发、不重试、不改授权。
 * 证据只有两种：这部手机这次登录发出的（[VehicleManager.traces]），和服务端的用车记录。车况只有最近一次，不能解释以前，所以不用。
 */
class CommandDiagnoser(private val vehicles: VehicleManager, private val session: SessionManager, private val clock: AppClock) {
    /** 哪次登录、看哪辆车、有哪些授权 */
    private data class Viewer(val loginId: Long, val vin: String, val access: String)

    /**
     * 现在有权看用车记录的人，没有权限时为 null。每次查询**前后各取一次**，不一样就不能给：
     * 手机里自己发出的操作也算记录，控车页确认刚下发的结果不走这里。
     */
    private fun viewer(): Viewer? {
        val login = session.current?.loginId ?: return null
        val car = vehicles.garage.value.current?.takeIf { it.allows(SharePermission.RECORDS, clock.nowMillis()) } ?: return null
        return Viewer(login, car.vin, vehicles.accessOf(car))
    }

    /**
     * @param commands 问的是哪些指令，空的表示都算
     * @param at 用户从几次里选的那一次，等于 [CommandEvidence.at]
     */
    suspend fun diagnose(commands: Set<ControlCommand>, from: Long, to: Long, at: Long? = null): AppResult<Diagnosis> {
        if (!vehicles.garage.value.loaded) (vehicles.refresh() as? AppResult.Failure)?.let { return it }
        val car = vehicles.garage.value.current ?: return AppResult.Failure(AppError.Validation(i18n("common_no_vehicle")))
        val now = clock.nowMillis()
        fun result(outcome: DiagnosisOutcome, subject: CommandEvidence? = null, evidence: List<CommandEvidence> = emptyList(), gaps: Set<DiagnosisGap> = emptySet()) =
            AppResult.Success(Diagnosis(commands, from, to, now, outcome, subject, evidence, gaps, car.denial(SharePermission.CONTROL, now)))

        // 没有看记录的权限时，也不拿手机里的记录代替
        val viewer = viewer() ?: return result(DiagnosisOutcome.NO_PERMISSION)
        val gaps = mutableSetOf<DiagnosisGap>()
        val records = records(from, to, gaps)
        // 查询期间换了账号、换了车、收回了授权：查到的不能给现在的人看
        val after = viewer()
        if (after != viewer) return if (after == null && session.loginId == viewer.loginId && vehicles.garage.value.current?.vin == viewer.vin) result(DiagnosisOutcome.NO_PERMISSION) else outdated()

        val related = commands.flatMap { it.sameTarget }.toSet()
        fun relevant(c: ControlCommand?) = related.isEmpty() || c in related
        val own = vehicles.traces().filter { it.at in from..to && relevant(it.command) }.map { CommandEvidence(it.at, it.command, it.result, it.cause, it.detail, trace = it) }
        val server = records.filter { relevant(it.command) }.map { r ->
            CommandEvidence(
                r.createdAtMillis, r.command, r.result(now), detail = r.message.takeIf { r.state == CommandState.FAILED }.orEmpty(), operator = r.operator,
                maybeSame = own.any { it.command == r.command && r.createdAtMillis - it.at in -NEAR_MS..NEAR_MS },
            )
        }
        val all = (own + server).sortedBy { it.at }
        fun asked(e: CommandEvidence) = commands.isEmpty() || e.command in commands
        val candidates = own.filter(::asked).ifEmpty { server.filter(::asked) }
        val subject = when {
            at != null -> (own + server).firstOrNull { it.at == at && asked(it) }
            // 这部手机发出的，问的就是最近那一次；用车记录里可能是别人操作的，有几次就要问清楚
            own.any(::asked) || candidates.size == 1 -> candidates.maxByOrNull { it.at }
            else -> null
        }
        val timeline = (if (subject == null) all else all.filter { it.at >= subject.at - AROUND_MS }).takeLast(MAX_EVIDENCE)
        return when {
            subject == null && candidates.isNotEmpty() -> result(DiagnosisOutcome.SEVERAL, evidence = candidates.sortedByDescending { it.at }.take(MAX_CHOICES), gaps = gaps)
            subject == null -> result(if (DiagnosisGap.RECORDS_FAILED in gaps) DiagnosisOutcome.QUERY_FAILED else DiagnosisOutcome.NO_RECORD, gaps = gaps)
            subject.trace != null && server.any { it.maybeSame && it.command == subject.command && it.at - subject.at in -NEAR_MS..NEAR_MS && it.result.contradicts(subject.result) } ->
                result(DiagnosisOutcome.CONFLICT, subject, timeline, gaps)
            subject.result == CommandResult.SUCCEEDED && all.any { it.at > subject.at && it.command != subject.command && it.result == CommandResult.SUCCEEDED && it.command in subject.command?.sameTarget.orEmpty() } ->
                result(DiagnosisOutcome.REVERSED, subject, timeline, gaps)
            else -> result(DiagnosisOutcome.FOUND, subject, timeline, gaps)
        }
    }

    /** 再查一次 [at] 那次操作的结果，不会重新下发。null 表示这部手机没有它的记录了 */
    suspend fun recheck(at: Long): AppResult<CommandTrace?> {
        val viewer = viewer() ?: return vehicles.garage.value.current?.denial(SharePermission.RECORDS, clock.nowMillis())?.let { AppResult.Failure(AppError.Validation(it)) } ?: outdated()
        val trace = vehicles.traces().firstOrNull { it.at == at } ?: return AppResult.Success(null)
        vehicles.checkResult(trace)
        if (viewer() != viewer) return outdated()
        return AppResult.Success(vehicles.traces().firstOrNull { it.at == at })
    }

    private fun outdated() = AppResult.Failure(AppError.Validation(i18n("vehicle_confirm_outdated")))

    /** 新的在前，翻到 [from] 之前为止 */
    private suspend fun records(from: Long, to: Long, gaps: MutableSet<DiagnosisGap>): List<CommandRecord> {
        val found = mutableListOf<CommandRecord>()
        var cursor: String? = null
        repeat(MAX_PAGES) {
            val page = when (val r = vehicles.commandRecords(cursor, PAGE)) {
                is AppResult.Failure -> { gaps += DiagnosisGap.RECORDS_FAILED; return found }
                is AppResult.Success -> r.value
            }
            found += page.items.filter { it.createdAtMillis in from..to }
            cursor = page.nextKey
            if (cursor == null || page.items.any { it.createdAtMillis < from }) return found.distinctBy { it.id }
        }
        gaps += DiagnosisGap.RECORDS_INCOMPLETE
        return found.distinctBy { it.id }
    }

    private fun CommandRecord.result(now: Long) = when (state) {
        CommandState.SUCCESS -> CommandResult.SUCCEEDED
        CommandState.FAILED -> CommandResult.FAILED
        CommandState.PENDING -> if (now - createdAtMillis < RUNNING_MS) CommandResult.RUNNING else CommandResult.UNCONFIRMED
    }

    /** 一个说做成了，一个说没做成 */
    private fun CommandResult.contradicts(other: CommandResult) = isFinal && other.isFinal && (this == CommandResult.SUCCEEDED) != (other == CommandResult.SUCCEEDED)

    private companion object {
        const val PAGE = 20
        const val MAX_PAGES = 3
        const val MAX_EVIDENCE = 6
        const val MAX_CHOICES = 4
        const val NEAR_MS = 60_000L
        const val RUNNING_MS = 2 * 60_000L
        /** 时间线从那一次之前多久开始列 */
        const val AROUND_MS = 10 * 60_000L
    }
}
