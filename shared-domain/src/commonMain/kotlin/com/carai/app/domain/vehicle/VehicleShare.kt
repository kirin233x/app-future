package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Validators
import com.carai.app.domain.session.SessionManager
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 可以授权给别人的权限。看电量、续航、车门状态不用单独授权；再授权给别人、改车辆资料只有车主能做 */
enum class SharePermission(val id: String, private val zh: String, private val en: String, private val descriptionZh: String, private val descriptionEn: String) {
    CONTROL("control", "远程控车", "Remote control", "解锁、车窗、后备箱、空调和车辆模式", "Unlock, windows, trunk, climate and vehicle modes"),
    CHARGE("charge", "充电设置", "Charging settings", "充电上限和预约充电", "Charge limit and scheduled charging"),
    LOCATION("location", "车辆位置", "Vehicle location", "查看停在哪里，导航过去", "See where it is parked and navigate there"),
    RECORDS("records", "用车记录", "Vehicle history", "行程、充电和控车记录", "Trips, charging and control history");

    val label: String get() = tr(zh, en)
    val description: String get() = tr(descriptionZh, descriptionEn)
}

@Serializable
enum class ShareState(private val zh: String, private val en: String) {
    @SerialName("pending") PENDING("等待接受", "Pending"),
    @SerialName("active") ACTIVE("使用中", "Active"),
    @SerialName("declined") DECLINED("已拒绝", "Declined"),
    @SerialName("expired") EXPIRED("已到期", "Expired");

    val label: String get() = tr(zh, en)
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

/** 用车授权。被授权的车和自己的车一起出现在 `VehicleManager.garage` 里，`borrowed = true` */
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

/** 新增授权（[id] 为空）或修改：校验后再提交。修改时不看姓名和手机号 */
class SaveShareUseCase(private val repo: VehicleShareRepository, private val session: SessionManager, private val clock: AppClock) {
    suspend operator fun invoke(vin: String, id: String, request: ShareRequest): AppResult<VehicleShare> {
        val r = request.copy(name = request.name.trim(), phone = request.phone.trim())
        val error = when {
            id.isEmpty() && r.name.isEmpty() -> tr("请填写对方的称呼", "Enter a name for this person")
            id.isEmpty() && !Validators.isMobile(r.phone) -> tr("请输入正确的手机号", "Enter a valid phone number")
            id.isEmpty() && r.phone == session.current?.user?.phone -> tr("不能授权给自己", "You can't share with yourself")
            r.untilMillis != 0L && r.untilMillis <= clock.nowMillis() -> tr("到期时间要晚于现在", "End time must be in the future")
            else -> null
        }
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        return if (id.isEmpty()) repo.invite(vin, r) else repo.update(vin, id, ShareUpdate(r.permissions, r.untilMillis))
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
