package com.carai.app.domain.ota

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class UpdateState {
    /** 有新版本，还没下载。服务端给出这个版本不认识的状态时也按它处理，不会误当成可以安装 */
    @SerialName("available") AVAILABLE,
    @SerialName("downloading") DOWNLOADING,
    /** 下载好了，可以安装 */
    @SerialName("ready") READY,
    @SerialName("scheduled") SCHEDULED,
    @SerialName("installing") INSTALLING,
    /** 下载或安装失败，原因在 [SoftwareUpdate.message]，可以重试 */
    @SerialName("failed") FAILED;

    /** 车辆正在处理，要定时查询进度 */
    val busy: Boolean get() = this == DOWNLOADING || this == INSTALLING
}

/** 一个可以升级的版本。[progress] 0～1，只在 [UpdateState.busy] 时有意义 */
@Serializable
data class SoftwareUpdate(
    val version: String,
    val notes: List<String> = emptyList(),
    val sizeMb: Int = 0,
    val installMinutes: Int = 0,
    val state: UpdateState = UpdateState.AVAILABLE,
    val progress: Double = 0.0,
    val scheduledAtMillis: Long = 0,
    val message: String = "",
)

/** 车辆系统。[update] 为 null 表示已是最新；[autoInstall] 夜间自动升级 */
@Serializable
data class VehicleSoftware(val version: String, val installedAtMillis: Long = 0, val autoInstall: Boolean = false, val update: SoftwareUpdate? = null)

@Serializable
data class InstallRequest(val version: String, val atMillis: Long = 0)

@Serializable
data class AutoInstallRequest(val enabled: Boolean)

/** 车辆系统升级。都返回最新状态，页面直接替换。只有车主能用，车架号从 `VehicleManager.currentOwned` 取 */
interface VehicleSoftwareRepository {
    suspend fun software(vin: String): AppResult<VehicleSoftware>
    suspend fun download(vin: String, version: String): AppResult<VehicleSoftware>
    /** [atMillis] 为 0 表示马上安装 */
    suspend fun install(vin: String, version: String, atMillis: Long): AppResult<VehicleSoftware>
    suspend fun cancelSchedule(vin: String): AppResult<VehicleSoftware>
    suspend fun setAutoInstall(vin: String, enabled: Boolean): AppResult<VehicleSoftware>
}

class RemoteVehicleSoftwareRepository(private val http: HttpClient, private val clock: AppClock) : VehicleSoftwareRepository {
    override suspend fun software(vin: String) = http.get<ApiEnvelope<VehicleSoftware>>("/vehicles/$vin/software").unwrap()
    override suspend fun download(vin: String, version: String) =
        http.post<ApiEnvelope<VehicleSoftware>>("/vehicles/$vin/software/download", jsonBody(InstallRequest(version))).unwrap()
    override suspend fun install(vin: String, version: String, atMillis: Long): AppResult<VehicleSoftware> =
        if (atMillis != 0L && atMillis <= clock.nowMillis()) AppResult.Failure(AppError.Validation(tr("安装时间要晚于现在", "Install time must be in the future")))
        else http.post<ApiEnvelope<VehicleSoftware>>("/vehicles/$vin/software/install", jsonBody(InstallRequest(version, atMillis))).unwrap()
    override suspend fun cancelSchedule(vin: String) = http.delete<ApiEnvelope<VehicleSoftware>>("/vehicles/$vin/software/schedule").unwrap()
    override suspend fun setAutoInstall(vin: String, enabled: Boolean) =
        http.put<ApiEnvelope<VehicleSoftware>>("/vehicles/$vin/software/auto-install", jsonBody(AutoInstallRequest(enabled))).unwrap()
}
