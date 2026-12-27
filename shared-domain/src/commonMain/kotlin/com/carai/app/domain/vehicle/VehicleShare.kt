package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.i18n
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Validators
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.verify.Approval
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 可以授权给别人的权限。看电量、续航、车门状态不用单独授权；再授权给别人、改车辆资料只有车主能做 */
enum class SharePermission(val id: String, private val textId: String, private val descriptionTextId: String) {
    CONTROL("control", textId = "share_permission_control", descriptionTextId = "share_permission_control_description"),
    CHARGE("charge", textId = "share_permission_charge", descriptionTextId = "share_permission_charge_description"),
    LOCATION("location", textId = "share_permission_location", descriptionTextId = "share_permission_location_description"),
    RECORDS("records", textId = "share_permission_records", descriptionTextId = "share_permission_records_description");

    val label: String get() = i18n(textId)
    val description: String get() = i18n(descriptionTextId)
}

@Serializable
enum class ShareState(private val textId: String) {
    @SerialName("pending") PENDING(textId = "share_state_pending"),
    @SerialName("active") ACTIVE(textId = "share_state_active"),
    @SerialName("declined") DECLINED(textId = "share_state_declined"),
    @SerialName("expired") EXPIRED(textId = "share_state_expired");

    val label: String get() = i18n(textId)
}

/**
 * 车主发出的一条授权。[phone] 服务端返回时已脱敏；[permissions] 见 [SharePermission.id]
 * @param untilMillis 到什么时候为止，0 = 长期
 */
@Serializable
data class VehicleShare(
    val id: String,
    val name: String = "",
    val phone: String = "",
    val permissions: List<String> = emptyList(),
    val untilMillis: Long = 0,
    val state: ShareState = ShareState.PENDING,
)

@Serializable
data class ShareRequest(val name: String, val phone: String, val permissions: List<String>, val untilMillis: Long = 0)

/** 只改权限和期限：换人要重新邀请 */
@Serializable
data class ShareUpdate(val permissions: List<String>, val untilMillis: Long = 0)

/** 别人邀请我用他的车 */
@Serializable
data class ShareInvite(
    val id: String,
    val ownerName: String = "",
    val model: String = "",
    val plate: String = "",
    val permissions: List<String> = emptyList(),
    val untilMillis: Long = 0,
)

/** 自己的车什么都能做；被授权的车看 [Vehicle.permissions]。服务端也必须检查，这里只负责提前告诉用户 */
fun Vehicle.allows(permission: SharePermission): Boolean = !borrowed || permission.id in permissions

/** 用车授权的接口，车主这边由 [ShareService] 检查后调用，页面只用它。被授权的车和自己的车一起出现在 `VehicleManager.garage` 里，`borrowed = true` */
interface VehicleShareRepository {
    suspend fun shares(vin: String): AppResult<List<VehicleShare>>
    suspend fun invite(vin: String, request: ShareRequest): AppResult<VehicleShare>
    suspend fun update(vin: String, id: String, update: ShareUpdate): AppResult<VehicleShare>
    /** 收回授权，立即生效 */
    suspend fun revoke(vin: String, id: String): AppResult<Unit>
    /** 我收到的、还没处理的邀请 */
    suspend fun invites(): AppResult<List<ShareInvite>>
    suspend fun accept(id: String): AppResult<Vehicle>
    suspend fun decline(id: String): AppResult<Unit>
}

class RemoteVehicleShareRepository(private val http: HttpClient) : VehicleShareRepository {
    override suspend fun shares(vin: String) = http.get<ApiEnvelope<List<VehicleShare>>>("/vehicles/$vin/shares").unwrap()
    override suspend fun invite(vin: String, request: ShareRequest) = http.post<ApiEnvelope<VehicleShare>>("/vehicles/$vin/shares", jsonBody(request)).unwrap()
    override suspend fun update(vin: String, id: String, update: ShareUpdate) = http.put<ApiEnvelope<VehicleShare>>("/vehicles/$vin/shares/$id", jsonBody(update)).unwrap()
    override suspend fun revoke(vin: String, id: String) = http.delete<ApiEnvelope<Boolean>>("/vehicles/$vin/shares/$id").unwrap().map { }
    override suspend fun invites() = http.get<ApiEnvelope<List<ShareInvite>>>("/vehicle-invites").unwrap()
    override suspend fun accept(id: String) = http.post<ApiEnvelope<Vehicle>>("/vehicle-invites/$id/accept").unwrap()
    override suspend fun decline(id: String) = http.post<ApiEnvelope<Boolean>>("/vehicle-invites/$id/decline").unwrap().map { }
}

/** 准备好的授权，见 [ShareService.order]。[id] 为空是新增 */
data class ShareOrder(val loginId: Long?, val vin: String, val id: String, val request: ShareRequest)

/** 车主把车授权给别人。参数里的 `vin` 是页面上正显示的那辆车，中途换了车会失败 */
class ShareService(
    private val repo: VehicleShareRepository,
    private val vehicles: VehicleManager,
    private val session: SessionManager,
    private val clock: AppClock,
) {
    suspend fun list(vin: String): AppResult<List<VehicleShare>> = vehicles.currentOwned(vin).flatMap { repo.shares(vin) }

    /** 收回授权，立即生效。只会减少权限，不用验证身份 */
    suspend fun revoke(vin: String, id: String): AppResult<Unit> = vehicles.currentOwned(vin).flatMap { repo.revoke(vin, id) }

    /** 准备新增（[id] 为空）或修改：检查填写的内容，固定是哪次登录、哪辆车、给谁什么权限。修改时不看姓名和手机号 */
    suspend fun order(vin: String, id: String, request: ShareRequest): AppResult<ShareOrder> = vehicles.currentOwned(vin).flatMap {
        val r = request.copy(name = request.name.trim(), phone = request.phone.trim())
        val error = when {
            id.isEmpty() && r.name.isEmpty() -> i18n("vehicle_name_required")
            id.isEmpty() && !Validators.isMobile(r.phone) -> i18n("vehicle_invalid_phone")
            id.isEmpty() && r.phone == session.current?.user?.phone -> i18n("vehicle_share_with_self")
            r.untilMillis != 0L && r.untilMillis <= clock.nowMillis() -> i18n("vehicle_end_time_past")
            else -> null
        }
        if (error != null) AppResult.Failure(AppError.Validation(error)) else AppResult.Success(ShareOrder(session.loginId, vin, id, r))
    }

    /** 授权等于把车交给别人：准备之后换了车、换了登录，或没有有效的 [approval]，都不会提交 */
    suspend fun save(order: ShareOrder, approval: Approval): AppResult<VehicleShare> = order(order.vin, order.id, order.request).flatMap { now ->
        val (_, vin, id, r) = order
        when {
            now != order || !approval.covers(order, clock.nowMillis()) -> AppResult.Failure(AppError.Validation(i18n("vehicle_confirm_outdated")))
            id.isEmpty() -> repo.invite(vin, r)
            else -> repo.update(vin, id, ShareUpdate(r.permissions, r.untilMillis))
        }
    }

    companion object {
        const val MAX_NAME = 12
    }
}

/** 接受邀请后刷新车库，新车马上能选 */
class AcceptInviteUseCase(private val repo: VehicleShareRepository, private val vehicles: VehicleManager) {
    suspend operator fun invoke(id: String): AppResult<Vehicle> = when (val r = repo.accept(id)) {
        is AppResult.Failure -> r
        // 刷新失败不影响结果：车已经授权成功，下次进入会重新加载
        is AppResult.Success -> r.also { vehicles.refresh() }
    }
}
