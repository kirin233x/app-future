package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.tr
import com.carai.app.core.util.Validators
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 车辆的全局状态（单一数据源）：车库、当前车、当前车车况、执行中的指令。
 * 爱车 Tab、控车页、服务预约、路由前置条件都读这里；切换账号时自动清空。
 */
class VehicleManager(
    private val repo: VehicleRepository,
    private val session: SessionManager,
    private val cache: CacheStore,
    private val kv: KeyValueStore,
) {
    private val _garage = MutableStateFlow(GarageState())
    val garage: StateFlow<GarageState> = _garage.asStateFlow()

    private val _status = MutableStateFlow<VehicleStatus?>(null)
    /** 当前车的车况；先是缓存，刷新成功后为最新（看 updatedAtMillis） */
    val status: StateFlow<VehicleStatus?> = _status.asStateFlow()

    private val _running = MutableStateFlow<Set<ControlCommand>>(emptySet())
    /** 执行中的指令，按钮据此显示 loading */
    val running: StateFlow<Set<ControlCommand>> = _running.asStateFlow()

    private var uid: String? = session.current?.user?.id

    init {
        session.addListener { s ->
            if (s?.user?.id != uid) {
                uid = s?.user?.id
                _garage.value = GarageState()
                _status.value = null
                _running.value = emptySet()
                cache.removePrefix(CACHE_PREFIX)
            }
        }
    }

    suspend fun refresh(): AppResult<GarageState> {
        val owner = uid
        return repo.vehicles().map { list ->
            // 请求期间切换了账号：丢弃旧账号的数据
            if (owner == uid) setVehicles(list)
            _garage.value
        }
    }

    fun select(vin: String) {
        kv.putString(KEY_CURRENT, vin)
        _garage.value = _garage.value.copy(currentVin = vin)
        showCachedStatus()
    }

    suspend fun refreshStatus(): AppResult<VehicleStatus> {
        val vin = _garage.value.current?.vin ?: return noVehicle()
        val owner = uid
        return repo.status(vin).onSuccess { if (owner == uid) publish(it) }
    }

    /**
     * 下发指令并等待执行结果，成功后刷新车况。同一指令执行中重复调用会被拒绝。
     * 生物识别等二次确认在调用前由 UI 完成。
     */
    suspend fun control(command: ControlCommand, temperature: Double? = null): AppResult<VehicleStatus> {
        val vehicle = _garage.value.current ?: return noVehicle()
        val vin = vehicle.vin
        vehicle.denied(SharePermission.CONTROL)?.let { return it }
        if (!vehicle.supports(command)) return AppResult.Failure(AppError.Validation(tr("这款车不支持${VehicleFeature.of(command)?.label.orEmpty()}", "This vehicle doesn't support ${VehicleFeature.of(command)?.label.orEmpty()}")))
        if (command in _running.value) return AppResult.Failure(AppError.Validation(tr("指令执行中，请稍候", "Already in progress, please wait")))
        _running.value += command
        try {
            return repo.sendCommand(vin, ControlRequest(command, temperature))
                .flatMap { awaitResult(vin, it) }
                .flatMap { repo.status(vin) }
                .onSuccess { publish(it) }
        } finally {
            _running.value -= command
        }
    }

    /** 把目的地发到当前车的导航 */
    suspend fun sendDestination(destination: Destination): AppResult<Unit> = withCurrent(SharePermission.CONTROL) { repo.sendDestination(it, destination) }

    /** 当前车的控车记录 */
    suspend fun commandRecords(cursor: String?, size: Int): AppResult<Page<CommandRecord>> = withCurrent(SharePermission.RECORDS) { repo.commandRecords(it, cursor, size) }

    /** 当前车的充电设置 */
    suspend fun chargeSettings(): AppResult<ChargeSettings> = withCurrent(SharePermission.CHARGE) { repo.chargeSettings(it) }

    /** [vin] 用读到设置时的那辆车，避免中途换车后存到另一辆上 */
    suspend fun saveChargeSettings(vin: String, settings: ChargeSettings): AppResult<ChargeSettings> =
        settings.error()?.let { AppResult.Failure(AppError.Validation(it)) } ?: repo.saveChargeSettings(vin, settings)

    suspend fun bind(vin: String): AppResult<Vehicle> {
        val code = vin.trim().uppercase()
        if (!VIN_REGEX.matches(code)) return AppResult.Failure(AppError.Validation(tr("请输入 17 位车架号（不含 I、O、Q）", "Enter the 17-character VIN (no I, O or Q)")))
        return repo.bind(code).onSuccess { v ->
            setVehicles(_garage.value.vehicles.filterNot { it.vin == v.vin } + v)
            select(v.vin)
        }
    }

    /** 改名称、车牌；null 表示不改，车牌传空串表示清空 */
    suspend fun update(vin: String, name: String? = null, plate: String? = null): AppResult<Vehicle> {
        val request = UpdateVehicleRequest(name?.trim(), plate?.trim()?.uppercase())
        val error = request.name?.let(::nameError) ?: request.plate?.let(::plateError)
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        val owner = uid
        return repo.update(vin, request).onSuccess { new ->
            if (owner == uid) _garage.value = _garage.value.let { g -> g.copy(vehicles = g.vehicles.map { if (it.vin == vin) new else it }) }
        }
    }

    suspend fun unbind(vin: String): AppResult<Boolean> =
        repo.unbind(vin).onSuccess { setVehicles(_garage.value.vehicles.filterNot { it.vin == vin }) }

    private suspend fun awaitResult(vin: String, ticket: CommandTicket): AppResult<CommandTicket> =
        poll(intervalMs = 1_000, timeoutMs = 30_000, timeoutMessage = tr("车辆响应超时，请稍后查看车况", "The vehicle didn't respond in time. Check its status later.")) {
            when (val r = repo.commandResult(vin, ticket.id)) {
                is AppResult.Failure -> PollStep.Fail(r.error)
                is AppResult.Success -> when (r.value.state) {
                    CommandState.PENDING -> PollStep.Continue
                    CommandState.SUCCESS -> PollStep.Done(r.value)
                    CommandState.FAILED -> PollStep.Fail(AppError.Platform("command_failed", r.value.message.ifBlank { tr("指令执行失败", "The command failed") }))
                }
            }
        }

    private fun setVehicles(list: List<Vehicle>) {
        _garage.value = GarageState(loaded = true, vehicles = list, currentVin = kv.getString(KEY_CURRENT))
        showCachedStatus()
    }

    private fun showCachedStatus() {
        val vin = _garage.value.current?.vin
        if (_status.value?.vin == vin) return
        _status.value = vin?.let { cache.getEntry(cacheKey(it), VehicleStatus.serializer())?.value }
    }

    private fun publish(s: VehicleStatus) {
        cache.put(cacheKey(s.vin), s, VehicleStatus.serializer())
        // 请求期间切换了车辆：只写缓存，不覆盖当前车的车况
        if (_garage.value.current?.vin == s.vin) _status.value = s
    }

    private fun cacheKey(vin: String) = "${CACHE_PREFIX}status:$vin"

    /**
     * 当前车；没有绑车、或车主没有授权 [permission] 时失败。按车查数据的业务（场景、行程、升级…）都从这里取车架号。
     * 直接打开二级页时车库可能还没加载：先加载，失败时返回真实原因。
     */
    suspend fun currentFor(permission: SharePermission): AppResult<Vehicle> = current { it.denied(permission) }

    /** 只有车主能做的事：升级系统、授权给别人 */
    suspend fun currentOwned(): AppResult<Vehicle> =
        current { if (it.borrowed) AppResult.Failure(AppError.Validation(tr("只有车主能使用这个功能", "Only the owner can use this"))) else null }

    private suspend fun current(check: (Vehicle) -> AppResult.Failure?): AppResult<Vehicle> {
        if (!_garage.value.loaded) refresh().let { if (it is AppResult.Failure) return it }
        val vehicle = _garage.value.current ?: return noVehicle()
        return check(vehicle) ?: AppResult.Success(vehicle)
    }

    private suspend fun <T> withCurrent(permission: SharePermission, block: suspend (vin: String) -> AppResult<T>): AppResult<T> =
        currentFor(permission).flatMap { block(it.vin) }

    private fun Vehicle.denied(permission: SharePermission): AppResult.Failure? =
        if (allows(permission)) null else AppResult.Failure(AppError.Validation(tr("车主没有授权你使用「${permission.label}」", "The owner hasn't given you access to “${permission.label}”")))

    private fun noVehicle() = AppResult.Failure(AppError.Validation(tr("请先绑定车辆", "Add a vehicle first")))

    companion object {
        const val MAX_NAME = 12

        /** 不合格时的提示，合格时为 null */
        fun nameError(text: String): String? = when {
            text.isBlank() -> tr("名称不能为空", "Name can't be empty")
            text.trim().length > MAX_NAME -> tr("最多 $MAX_NAME 个字", "Up to $MAX_NAME characters")
            else -> null
        }

        /** 可以为空：新车还没上牌 */
        fun plateError(text: String): String? = if (text.isBlank() || Validators.isPlate(text)) null else tr("请输入正确的车牌号", "Enter a valid plate number")

        private const val CACHE_PREFIX = "vehicle:"
        private const val KEY_CURRENT = "current_vin"
        private val VIN_REGEX = Regex("[A-HJ-NPR-Z0-9]{17}")
    }
}
