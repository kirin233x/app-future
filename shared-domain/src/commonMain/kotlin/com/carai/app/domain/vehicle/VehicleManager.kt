package com.carai.app.domain.vehicle

import com.carai.app.core.cache.CacheStore
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.OrderedState
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.putObject
import com.carai.app.core.storage.getObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import com.carai.app.core.util.Validators
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.verify.Approval
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * 一条准备好的控车指令，见 [VehicleManager.order]。
 * `==` 比较内容（用户确认的是什么），[operationId] 是第几次操作：内容一样的两次操作也不同，查结果只认它
 */
data class ControlOrder(val loginId: Long?, val vin: String, val command: ControlCommand, val temperature: Double?) {
    val operationId: String = Ids.uuid()
}

/**
 * 车辆的全局状态（单一数据源）：车库、当前车、当前车车况、执行中的指令。
 * 爱车 Tab、服务预约、路由前置条件都读这里；退出或重新登录时自动清空。
 *
 * 全部数据放在一个 [State] 里原子地换，重新登录就整个换掉。每个异步操作开始时记下是第几次登录，
 * 写结果时和 [State.login] 对不上就丢弃；同一次登录里，先发出、后返回的结果由 [OrderedState] 丢弃：车况按车架号区分，车库是 [GARAGE]。
 */
class VehicleManager(
    private val repo: VehicleRepository,
    private val session: SessionManager,
    cache: CacheStore,
    private val accounts: AccountStores,
    /** 存没有结果的控车记录，退出登录就清空 */
    kv: KeyValueStore,
    private val clock: AppClock,
    channels: List<CommandChannel>,
) {
    /** 按账号隔离，退出登录时由 AppGraph 统一清掉 */
    private val cache = cache.namespace("vehicle", perUser = true)

    /** [store] 是这个账号的存储，记着选了哪辆车；[latest] 是这次运行中每辆车最新的车况，本地缓存按它写；[loadedAt] 是什么时候取的 */
    private data class State(
        val login: Long?,
        val store: KeyValueStore,
        val garage: GarageState = GarageState(),
        val status: VehicleStatus? = null,
        val latest: Map<String, VehicleStatus> = emptyMap(),
        val loadedAt: Map<String, Long> = emptyMap(),
    )

    private val data = OrderedState(empty(session.current))

    val garage: StateFlow<GarageState> = data.view { it.garage }

    /** 当前车的车况；先是缓存，刷新成功后为最新（看 updatedAtMillis） */
    val status: StateFlow<VehicleStatus?> = data.view { it.status }

    private val sender = CommandSender(channels, CommandLedger(kv, clock, session.current)) { session.current?.user?.id }
    /** 执行中的指令，含不是当前车的。按钮的 loading 用 `running.of(vin)` */
    val running: StateFlow<List<RunningCommand>> = sender.running

    init {
        session.addListener { s ->
            if (s?.loginId != data.value.login) {
                data.update { empty(s) }
                sender.reset()
            }
        }
    }

    private fun empty(session: Session?) = State(session?.loginId, accounts.of(session?.user?.id))

    /** 还是 [loginId] 那次登录才改 */
    private fun State.ifLogin(loginId: Long?, change: State.() -> State): State? = if (login == loginId) change() else null

    suspend fun refresh(): AppResult<GarageState> {
        val loginId = session.loginId
        repeat(REFRESH_TRIES) {
            val ticket = data.start()
            when (val r = repo.vehicles()) {
                is AppResult.Failure -> return r
                is AppResult.Success -> {
                    val written = data.commit(GARAGE, ticket) { s -> s.ifLogin(loginId) { withVehicles(r.value) } }
                    if (written || session.loginId != loginId) return AppResult.Success(garage.value)
                    // 请求途中绑定、解绑、改名了：这份列表可能是之前的，重新拉一份
                }
            }
        }
        return AppResult.Success(garage.value)
    }

    fun select(vin: String) {
        data.update { it.withCurrent(vin) }
        saveCurrent()
    }

    /** 用户拖动排的顺序，存在本机，按账号分开；[vins] 里没有的（刚绑的）排在最后 */
    fun reorder(vins: List<String>) {
        // 没选过车时「当前车」就是第一辆，排序不能把它换掉
        data.update { s -> s.copy(garage = s.garage.copy(vehicles = s.garage.vehicles.inOrder(vins), currentVin = s.garage.current?.vin)) }
        data.settled({ s -> s.store to s.garage.vehicles.map { it.vin } }) { (kv, order) -> kv.putObject(KEY_ORDER, order) }
    }

    private fun List<Vehicle>.inOrder(vins: List<String>) = sortedBy { v -> vins.indexOf(v.vin).let { if (it < 0) vins.size else it } }

    private fun saveCurrent() = data.settled({ s -> s.garage.currentVin?.let { s.store to it } }) { (kv, vin) -> kv.putString(KEY_CURRENT, vin) }

    /** [fresh]：已经知道车况变了（推送、场景执行完），不能用变化之前发出的请求 */
    suspend fun refreshStatus(fresh: Boolean = false): AppResult<VehicleStatus> {
        val car = garage.value.current ?: return noVehicle()
        val loginId = session.loginId
        if (car.expired(clock.nowMillis())) return invalid(i18n("vehicle_access_expired"))
        return loadStatus(car.vin, loginId, fresh)
    }

    /** 切回一辆车、看得见时静默更新用：不到 [maxAgeMillis] 之前取过的直接用，不请求 */
    suspend fun freshenStatus(maxAgeMillis: Long): AppResult<VehicleStatus> {
        val s = data.value
        val vin = s.garage.current?.vin
        // 时间被往回调过时差是负的，也当作旧的
        val recent = s.loadedAt[vin]?.let { clock.nowMillis() - it in 0 until maxAgeMillis } == true
        return s.latest[vin]?.takeIf { recent }?.let { AppResult.Success(it) } ?: refreshStatus()
    }

    /** 准备一条指令：固定是哪次登录、哪辆车、什么参数，并检查能不能执行。给用户确认的和最后执行的都是它 */
    suspend fun order(command: ControlCommand, temperature: Double? = null): AppResult<ControlOrder> =
        currentFor(SharePermission.CONTROL).flatMap { vehicle ->
            vehicle.blocked(command, status.value, clock.nowMillis())?.let { invalid(it.message) }
                ?: AppResult.Success(ControlOrder(session.loginId, vehicle.vin, command, temperature))
        }

    /** 马上下发一条指令。[ControlCommand.warning] 不为空的要先走 [order] 让用户确认 */
    suspend fun control(command: ControlCommand, temperature: Double? = null, approval: Approval? = null): AppResult<VehicleStatus> =
        order(command, temperature).flatMap { control(it, approval) }

    /**
     * 下发指令并等待执行结果，成功后刷新车况。同一辆车上控制同一个东西的指令执行中会被拒绝，
     * 一个 [order] 最多下发一次。
     * 等不到结果时返回 [isCommandUnknown] 的错误：不能说失败，也不要重发，用 [checkResult] 查。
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
        val (loginId, vin) = order
        val vehicle = garage.value.vehicles.firstOrNull { it.vin == vin } ?: return outdated()
        return sender.send(vehicle, order, active = { session.loginId == loginId }) { finish(vin, loginId, it) }
    }

    /** 再查一次 [order] 这一次操作的结果，不会重新下发。没有记录时返回 [isCommandUnknown]，不会当成成功 */
    suspend fun checkResult(order: ControlOrder): AppResult<VehicleStatus> {
        if (session.loginId != order.loginId) return ended()
        return finish(order.vin, order.loginId, sender.check(order.operationId))
    }

    /** 这次登录从这部手机对当前车发出的控车，查原因用。有结果的只留 10 分钟，不是完整历史 */
    fun traces(): List<CommandTrace> = garage.value.current?.let { sender.traces(session.loginId, it.vin) }.orEmpty()

    /** [traces] 可能变了，内容不重要 */
    internal val traceChanges: Flow<*> get() = sender.traceChanges

    /** 再查一次 [trace] 的结果，不会重新下发 */
    suspend fun checkResult(trace: CommandTrace): AppResult<VehicleStatus> {
        val vin = garage.value.current?.vin ?: return noVehicle()
        if (traces().none { it.operationId == trace.operationId }) return outdated()
        return finish(vin, session.loginId, sender.check(trace.operationId))
    }

    private suspend fun finish(vin: String, loginId: Long?, result: AppResult<Unit>): AppResult<VehicleStatus> {
        if (session.loginId != loginId) return ended()
        if (result is AppResult.Failure) {
            recheckAccess(result)
            if (result.error.isCommandUnknown) latestStatus(vin, loginId)
            return result
        }
        val status = latestStatus(vin, loginId)
        return if (session.loginId == loginId) AppResult.Success(status) else ended()
    }

    /** 指令执行后的车况。刷新失败不代表指令失败：原来的车况里会被指令改变的部分改成「没有上报」 */
    private suspend fun latestStatus(vin: String, loginId: Long?): VehicleStatus {
        val ticket = data.start()
        return when (val r = loadStatus(vin, loginId, fresh = true, ticket)) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> {
                fun State.doubted(): VehicleStatus = (latest[vin] ?: status?.takeIf { it.vin == vin } ?: VehicleStatus(vin, 0, 0.0, 0.0)).let { it.copy(reported = it.reported - CONTROLLED) }
                publish(vin, loginId, ticket, loaded = false) { doubted() }
                data.value.let { it.latest[vin] ?: it.doubted() }
            }
        }
    }

    private fun statusIsLive(): Boolean {
        val s = status.value ?: return false
        return s.vin == garage.value.current?.vin && listOf(StatusPart.MOTION, StatusPart.ENERGY).all { s.freshness(it, clock.nowMillis()) == Freshness.LIVE }
    }

    /** 把目的地发到当前车的导航 */
    suspend fun sendDestination(destination: Destination): AppResult<Unit> = withCurrent(SharePermission.CONTROL, VehicleAbility.DESTINATION) { repo.sendDestination(it, destination) }

    /** 现在对 [vehicle] 有哪些权限，只用来比较有没有变 */
    fun accessOf(vehicle: Vehicle): String = "${vehicle.role.id} ${vehicle.permissions.sorted()} ${vehicle.expired(clock.nowMillis())}"

    /** 当前车的控车记录 */
    suspend fun commandRecords(cursor: String?, size: Int): AppResult<Page<CommandRecord>> = withCurrent(SharePermission.RECORDS) { repo.commandRecords(it, cursor, size) }

    /** 当前车的充电设置 */
    suspend fun chargeSettings(): AppResult<ChargeSettings> = withCurrent(SharePermission.CHARGE, VehicleAbility.CHARGE_SETTINGS) { repo.chargeSettings(it) }

    /** [vin] 用读到设置时的那辆车，避免中途换车后存到另一辆上 */
    suspend fun saveChargeSettings(vin: String, settings: ChargeSettings): AppResult<ChargeSettings> =
        (settings.error() ?: garage.value.vehicles.firstOrNull { it.vin == vin }?.denial(SharePermission.CHARGE, clock.nowMillis()))?.let(::invalid)
            ?: repo.saveChargeSettings(vin, settings).also { recheckAccess(it) }

    suspend fun bind(vin: String): AppResult<Vehicle> {
        val code = vin.trim().uppercase()
        if (!VIN_REGEX.matches(code)) return invalid(i18n("vehicle_invalid_vin"))
        val loginId = session.loginId
        return repo.bind(code).onSuccess { v ->
            val added = data.edit(GARAGE) { s -> s.ifLogin(loginId) { withVehicles(garage.vehicles.filterNot { it.vin == v.vin } + v).withCurrent(v.vin) } }
            if (added) saveCurrent()
        }
    }

    /** 改名称、车牌；null 表示不改，车牌传空串表示清空 */
    suspend fun update(vin: String, name: String? = null, plate: String? = null): AppResult<Vehicle> {
        val request = UpdateVehicleRequest(name?.trim(), plate?.trim()?.uppercase())
        val error = request.name?.let(::nameError) ?: request.plate?.let(::plateError)
        if (error != null) return invalid(error)
        val loginId = session.loginId
        return repo.update(vin, request).onSuccess { new ->
            data.edit(GARAGE) { s -> s.ifLogin(loginId) { copy(garage = garage.copy(vehicles = garage.vehicles.map { if (it.vin == vin) new else it })) } }
        }
    }

    suspend fun unbind(vin: String): AppResult<Boolean> {
        val loginId = session.loginId
        return repo.unbind(vin).onSuccess {
            data.edit(GARAGE) { s -> s.ifLogin(loginId) { withVehicles(garage.vehicles.filterNot { it.vin == vin }) } }
        }
    }

    private fun State.withVehicles(list: List<Vehicle>) = copy(garage = GarageState(loaded = true, vehicles = list.inOrder(store.getObject<List<String>>(KEY_ORDER).orEmpty()), currentVin = garage.currentVin ?: store.getString(KEY_CURRENT))).withKnownStatus()

    private fun State.withCurrent(vin: String) = copy(garage = garage.copy(currentVin = vin)).withKnownStatus()

    /** 换了车：先显示这辆车已知的车况 */
    private fun State.withKnownStatus(): State {
        // 授权到期后不再显示别人的车况，缓存里的也不行
        val vin = garage.current?.takeUnless { it.expired(clock.nowMillis()) }?.vin
        if (vin != null && status?.vin == vin) return this
        return copy(status = vin?.let { latest[it] ?: cache.getEntry(statusKey(it), VehicleStatus.serializer())?.value })
    }

    /** 返回的是这次查到的；[status] 里已经有更晚发出的结果时不再写 */
    private suspend fun loadStatus(vin: String, loginId: Long?, fresh: Boolean, ticket: Long = data.start()): AppResult<VehicleStatus> =
        repo.status(vin, fresh).onSuccess { s -> publish(vin, loginId, ticket) { s } }.also { recheckAccess(it) }

    private fun publish(vin: String, loginId: Long?, ticket: Long, loaded: Boolean = true, status: State.() -> VehicleStatus) {
        val written = data.commit(vin, ticket) { now ->
            now.ifLogin(loginId) {
                val s = status()
                // 请求期间切换了车辆：不覆盖当前车的车况
                val at = if (loaded) loadedAt + (vin to clock.nowMillis()) else loadedAt - vin
                copy(latest = latest + (vin to s), loadedAt = at, status = if (garage.current?.vin == vin) s else this.status)
            }
        }
        if (written) data.settled({ s -> s.latest[vin].takeIf { s.login == loginId } }) { cache.putIf(statusKey(vin), it, VehicleStatus.serializer()) { session.loginId == loginId } }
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
        if (!garage.value.loaded) refresh().let { if (it is AppResult.Failure) return it }
        val vehicle = garage.value.current ?: return noVehicle()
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
        private const val KEY_ORDER = "vehicle_order"
        private const val GARAGE = "garage"
        /** 控车指令会改变的部分 */
        private val CONTROLLED = setOf(StatusPart.DOORS.id, StatusPart.CLIMATE.id, StatusPart.FEATURES.id)
        private const val REFRESH_TRIES = 3
        private val VIN_REGEX = Regex("[A-HJ-NPR-Z0-9]{17}")
    }
}
