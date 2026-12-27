package com.carai.app.domain.vehicle

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.RequestOrder
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.Validators
import com.carai.app.core.util.poll
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.verify.Approval
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 正在执行的一条指令。每次执行是一个新对象，结束时只移除自己，不影响后来的同一条指令 */
class RunningCommand internal constructor(val vin: String, val command: ControlCommand)

/** 一条准备好的控车指令，见 [VehicleManager.order] */
data class ControlOrder(val loginId: Long?, val vin: String, val command: ControlCommand, val temperature: Double?)

/** 这辆车正在执行的指令 */
fun List<RunningCommand>.of(vin: String): Set<ControlCommand> = filter { it.vin == vin }.map { it.command }.toSet()

/**
 * 车辆的全局状态（单一数据源）：车库、当前车、当前车车况、执行中的指令。
 * 爱车 Tab、控车页、服务预约、路由前置条件都读这里；退出或重新登录时自动清空。
 *
 * 每个异步操作开始时记下是第几次登录，写结果一律经过 [ifSameLogin]：重新登录之后才返回的旧结果会被丢弃。
 * 同一次登录里，先发出、后返回的结果由 [order] 丢弃：车况按车架号区分，车库是 [GARAGE]。
 */
class VehicleManager(
    private val repo: VehicleRepository,
    private val session: SessionManager,
    cache: CacheStore,
    private val kv: KeyValueStore,
    private val clock: AppClock,
) {
    /** 按账号隔离，退出登录时由 AppGraph 统一清掉 */
    private val cache = cache.namespace("vehicle", perUser = true)

    private val _garage = MutableStateFlow(GarageState())
    val garage: StateFlow<GarageState> = _garage.asStateFlow()

    private val _status = MutableStateFlow<VehicleStatus?>(null)
    /** 当前车的车况；先是缓存，刷新成功后为最新（看 updatedAtMillis） */
    val status: StateFlow<VehicleStatus?> = _status.asStateFlow()

    private val _running = MutableStateFlow<List<RunningCommand>>(emptyList())
    /** 执行中的指令，含不是当前车的。按钮的 loading 用 `running.of(vin)` */
    val running: StateFlow<List<RunningCommand>> = _running.asStateFlow()

    private val order = RequestOrder()
    private var login: Long? = session.loginId

    init {
        session.addListener { s ->
            if (s?.loginId != login) {
                login = s?.loginId
                reset()
            }
        }
    }

    private fun reset() {
        _garage.value = GarageState()
        _status.value = null
        _running.value = emptyList()
    }

    /** 还是 [loginId] 那次登录才执行 [write]。写到一半在另一条线程换了登录时，清掉刚写的 */
    private fun ifSameLogin(loginId: Long?, write: () -> Unit) {
        if (session.loginId != loginId) return
        write()
        if (session.loginId != loginId) reset()
    }

    suspend fun refresh(): AppResult<GarageState> {
        val loginId = session.loginId
        repeat(REFRESH_TRIES) {
            val ticket = order.start()
            when (val r = repo.vehicles()) {
                is AppResult.Failure -> return r
                is AppResult.Success -> {
                    var written = false
                    ifSameLogin(loginId) { if (order.accept(GARAGE, ticket)) { setVehicles(r.value); written = true } }
                    if (written || session.loginId != loginId) return AppResult.Success(_garage.value)
                    // 请求途中绑定、解绑、改名了：这份列表可能是之前的，重新拉一份
                }
            }
        }
        return AppResult.Success(_garage.value)
    }

    fun select(vin: String) {
        kv.putString(KEY_CURRENT, vin)
        _garage.value = _garage.value.copy(currentVin = vin)
        showCachedStatus()
    }

    /** [fresh]：已经知道车况变了（推送、场景执行完），不能用变化之前发出的请求 */
    suspend fun refreshStatus(fresh: Boolean = false): AppResult<VehicleStatus> {
        val car = _garage.value.current ?: return noVehicle()
        val loginId = session.loginId
        if (car.expired(clock.nowMillis())) return invalid(i18n("vehicle_access_expired"))
        return loadStatus(car.vin, loginId, fresh)
    }

    /** 准备一条指令：固定是哪次登录、哪辆车、什么参数，并检查能不能执行。给用户确认的和最后执行的都是它 */
    suspend fun order(command: ControlCommand, temperature: Double? = null): AppResult<ControlOrder> =
        currentFor(SharePermission.CONTROL).flatMap { vehicle ->
            vehicle.blocked(command, _status.value, clock.nowMillis())?.let { invalid(it.message) }
                ?: AppResult.Success(ControlOrder(session.loginId, vehicle.vin, command, temperature))
        }

    /** 马上下发一条指令。[ControlCommand.warning] 不为空的要先走 [order] 让用户确认 */
    suspend fun control(command: ControlCommand, temperature: Double? = null, approval: Approval? = null): AppResult<VehicleStatus> =
        order(command, temperature).flatMap { control(it, approval) }

    /**
     * 下发指令并等待执行结果，成功后刷新车况。同一辆车的同一条指令执行中会被拒绝。
     * 准备之后换了车、换了登录、车开走了，或高风险指令没有有效的 [approval]，都不会下发。
     */
    suspend fun control(order: ControlOrder, approval: Approval? = null): AppResult<VehicleStatus> {
        // 用户确认可能花了一会儿：要看车况的指令，车况不够新就先刷新，下面再检查一遍。刷新失败由服务端判断
        if (order.command.dependsOnStatus && !statusIsLive()) refreshStatus()
        val now = when (val r = order(order.command, order.temperature)) {
            is AppResult.Failure -> return r
            is AppResult.Success -> r.value
        }
        if (now != order || (order.command.warning != null && approval?.covers(order, clock.nowMillis()) != true)) return outdated()
        val (loginId, vin, command, temperature) = order
        val mine = occupy(vin, command) ?: return invalid(i18n("vehicle_command_running"))
        try {
            return repo.sendCommand(vin, ControlRequest(command, temperature))
                .flatMap { awaitResult(vin, it, loginId) }
                .flatMap { if (session.loginId == loginId) loadStatus(vin, loginId, fresh = true) else ended() }
                .also { recheckAccess(it) }
        } finally {
            _running.update { list -> list.filterNot { it === mine } }
        }
    }

    private fun statusIsLive(): Boolean {
        val s = _status.value ?: return false
        return s.vin == _garage.value.current?.vin && listOf(StatusPart.MOTION, StatusPart.ENERGY).all { s.freshness(it, clock.nowMillis()) == Freshness.LIVE }
    }

    /** 同一辆车的同一条指令正在执行时返回 null */
    private fun occupy(vin: String, command: ControlCommand): RunningCommand? {
        val mine = RunningCommand(vin, command)
        val before = _running.getAndUpdate { list -> if (command in list.of(vin)) list else list + mine }
        return mine.takeUnless { command in before.of(vin) }
    }

    /** 把目的地发到当前车的导航 */
    suspend fun sendDestination(destination: Destination): AppResult<Unit> = withCurrent(SharePermission.CONTROL, VehicleAbility.DESTINATION) { repo.sendDestination(it, destination) }

    /** 当前车的控车记录 */
    suspend fun commandRecords(cursor: String?, size: Int): AppResult<Page<CommandRecord>> = withCurrent(SharePermission.RECORDS) { repo.commandRecords(it, cursor, size) }

    /** 当前车的充电设置 */
    suspend fun chargeSettings(): AppResult<ChargeSettings> = withCurrent(SharePermission.CHARGE, VehicleAbility.CHARGE_SETTINGS) { repo.chargeSettings(it) }

    /** [vin] 用读到设置时的那辆车，避免中途换车后存到另一辆上 */
    suspend fun saveChargeSettings(vin: String, settings: ChargeSettings): AppResult<ChargeSettings> =
        (settings.error() ?: _garage.value.vehicles.firstOrNull { it.vin == vin }?.denial(SharePermission.CHARGE, clock.nowMillis()))?.let(::invalid)
            ?: repo.saveChargeSettings(vin, settings).also { recheckAccess(it) }

    suspend fun bind(vin: String): AppResult<Vehicle> {
        val code = vin.trim().uppercase()
        if (!VIN_REGEX.matches(code)) return invalid(i18n("vehicle_invalid_vin"))
        val loginId = session.loginId
        return repo.bind(code).onSuccess { v ->
            ifSameLogin(loginId) {
                order.accept(GARAGE, order.start())
                setVehicles(_garage.value.vehicles.filterNot { it.vin == v.vin } + v)
                select(v.vin)
            }
        }
    }

    /** 改名称、车牌；null 表示不改，车牌传空串表示清空 */
    suspend fun update(vin: String, name: String? = null, plate: String? = null): AppResult<Vehicle> {
        val request = UpdateVehicleRequest(name?.trim(), plate?.trim()?.uppercase())
        val error = request.name?.let(::nameError) ?: request.plate?.let(::plateError)
        if (error != null) return invalid(error)
        val loginId = session.loginId
        return repo.update(vin, request).onSuccess { new ->
            ifSameLogin(loginId) {
                order.accept(GARAGE, order.start())
                _garage.update { g -> g.copy(vehicles = g.vehicles.map { if (it.vin == vin) new else it }) }
            }
        }
    }

    suspend fun unbind(vin: String): AppResult<Boolean> {
        val loginId = session.loginId
        return repo.unbind(vin).onSuccess {
            ifSameLogin(loginId) {
                order.accept(GARAGE, order.start())
                setVehicles(_garage.value.vehicles.filterNot { it.vin == vin })
            }
        }
    }

    private suspend fun awaitResult(vin: String, ticket: CommandTicket, loginId: Long?): AppResult<CommandTicket> =
        poll(intervalMs = 1_000, timeoutMs = 30_000, timeoutMessage = i18n("common_vehicle_timeout")) {
            when (val r = if (session.loginId == loginId) repo.commandResult(vin, ticket.id) else ended()) {
                is AppResult.Failure -> PollStep.Fail(r.error)
                is AppResult.Success -> when (r.value.state) {
                    CommandState.PENDING -> PollStep.Continue
                    CommandState.SUCCESS -> PollStep.Done(r.value)
                    CommandState.FAILED -> PollStep.Fail(AppError.Platform("command_failed", r.value.message.ifBlank { i18n("vehicle_command_failed") }))
                }
            }
        }

    private fun setVehicles(list: List<Vehicle>) {
        _garage.value = GarageState(loaded = true, vehicles = list, currentVin = kv.getString(KEY_CURRENT))
        showCachedStatus()
    }

    private fun showCachedStatus() {
        // 授权到期后不再显示别人的车况，缓存里的也不行
        val vin = _garage.value.current?.takeUnless { it.expired(clock.nowMillis()) }?.vin
        if (vin != null && _status.value?.vin == vin) return
        _status.value = vin?.let { cache.getEntry(statusKey(it), VehicleStatus.serializer())?.value }
    }

    /** 返回的是这次查到的；[status] 里已经有更晚发出的结果时不再写 */
    private suspend fun loadStatus(vin: String, loginId: Long?, fresh: Boolean): AppResult<VehicleStatus> {
        val ticket = order.start()
        return repo.status(vin, fresh).onSuccess { s -> ifSameLogin(loginId) { if (order.accept(vin, ticket)) publish(s) } }.also { recheckAccess(it) }
    }

    private fun publish(s: VehicleStatus) {
        cache.put(statusKey(s.vin), s, VehicleStatus.serializer())
        // 请求期间切换了车辆：只写缓存，不覆盖当前车的车况
        if (_garage.value.current?.vin == s.vin) _status.value = s
    }

    private fun statusKey(vin: String) = "status:$vin"

    /**
     * 当前车；没有绑车、或车主没有授权 [permission] 时失败。按车查数据的业务（场景、行程、升级…）都从这里取车架号。
     * 直接打开二级页时车库可能还没加载：先加载，失败时返回真实原因。
     */
    suspend fun currentFor(permission: SharePermission): AppResult<Vehicle> = current { it.denial(permission, clock.nowMillis()) }

    /** 只有车主能做的事：升级系统、授权给别人 */
    suspend fun currentOwned(): AppResult<Vehicle> =
        current { it.ownerDenial() }

    /** 同上，并且还是用户看着的那辆 [vin]：中途换了车就失败，不会做到另一辆车上 */
    suspend fun currentOwned(vin: String): AppResult<Vehicle> =
        currentOwned().flatMap { if (it.vin == vin) AppResult.Success(it) else outdated() }

    private suspend fun current(denial: (Vehicle) -> String?): AppResult<Vehicle> {
        if (!_garage.value.loaded) refresh().let { if (it is AppResult.Failure) return it }
        val vehicle = _garage.value.current ?: return noVehicle()
        return denial(vehicle)?.let(::invalid) ?: AppResult.Success(vehicle)
    }

    private suspend fun <T> withCurrent(permission: SharePermission, ability: VehicleAbility? = null, block: suspend (vin: String) -> AppResult<T>): AppResult<T> =
        currentFor(permission).flatMap { car -> ability?.let(car::unsupportedReason)?.let(::invalid) ?: block(car.vin).also { recheckAccess(it) } }

    /** 服务端说没有权限：车主刚收回或改了授权，手机里的已经过时，重新拉一份，页面随之变化 */
    private suspend fun recheckAccess(result: AppResult<*>) {
        val error = (result as? AppResult.Failure)?.error
        if (error is AppError.Business && error.code == ACCESS_DENIED) refresh()
    }

    private fun invalid(message: String) = AppResult.Failure(AppError.Validation(message))

    /** 发起操作的那次登录已经结束，剩下的步骤不能再用现在的身份去做 */
    private fun ended() = AppResult.Failure(AppError.Unauthorized())

    private fun outdated() = invalid(i18n("vehicle_confirm_outdated"))

    private fun noVehicle() = invalid(i18n("common_no_vehicle"))

    companion object {
        const val MAX_NAME = 12

        /** 不合格时的提示，合格时为 null */
        fun nameError(text: String): String? = when {
            text.isBlank() -> i18n("vehicle_name_empty")
            text.trim().length > MAX_NAME -> i18n("vehicle_name_too_long", MAX_NAME)
            else -> null
        }

        /** 可以为空：新车还没上牌 */
        fun plateError(text: String): String? = if (text.isBlank() || Validators.isPlate(text)) null else i18n("vehicle_invalid_plate")

        private const val KEY_CURRENT = "current_vin"
        private const val GARAGE = "garage"
        private const val REFRESH_TRIES = 3
        private val VIN_REGEX = Regex("[A-HJ-NPR-Z0-9]{17}")
    }
}
