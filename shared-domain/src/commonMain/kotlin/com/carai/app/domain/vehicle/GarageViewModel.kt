package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [invites]：别人发来的用车邀请；[error]：车库没加载出来的原因，只在还没有内容时显示成错误页 */
data class GarageUiState(val invites: List<ShareInvite> = emptyList(), val error: AppError? = null)

/** 我的车辆。车库是全局状态，直接用 [VehicleManager] 的 [garage]，这里不另存一份 */
class GarageViewModel(
    private val scope: CoroutineScope,
    private val vehicles: VehicleManager,
    private val shares: VehicleShareRepository,
    private val acceptInvite: AcceptInviteUseCase,
) {
    val garage: StateFlow<GarageState> = vehicles.garage

    private val _state = MutableStateFlow(GarageUiState())
    val state: StateFlow<GarageUiState> = _state.asStateFlow()

    private var loading: Job? = null
    private var loadingInvites: Job? = null

    init { load() }

    /** 加载车库和邀请；失败后重试也用它 */
    fun load() {
        loading?.cancel()
        _state.update { it.copy(error = null) }
        loading = scope.launch { vehicles.refresh().onFailure { e -> _state.update { it.copy(error = e) } } }
        loadInvites()
    }

    fun select(vin: String) = vehicles.select(vin)

    suspend fun rename(vin: String, name: String): AppResult<Vehicle> = vehicles.update(vin, name = name)

    /** 传空串表示清空 */
    suspend fun changePlate(vin: String, plate: String): AppResult<Vehicle> = vehicles.update(vin, plate = plate)

    /** 解绑；被授权的车是归还 */
    suspend fun unbind(vin: String): AppResult<Boolean> = vehicles.unbind(vin)

    /** 失败多半是邀请已失效，所以不管成不成功都重新加载邀请 */
    suspend fun accept(invite: ShareInvite): AppResult<Vehicle> = acceptInvite(invite.id).also { loadInvites() }

    suspend fun decline(invite: ShareInvite): AppResult<Unit> = shares.decline(invite.id).onSuccess { loadInvites() }

    /** 邀请是附带的内容，加载失败不打扰用户 */
    private fun loadInvites() {
        loadingInvites?.cancel()
        loadingInvites = scope.launch { shares.invites().onSuccess { list -> _state.update { it.copy(invites = list) } } }
    }
}
