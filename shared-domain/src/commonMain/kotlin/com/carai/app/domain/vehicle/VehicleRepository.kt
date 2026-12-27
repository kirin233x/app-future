package com.carai.app.domain.vehicle

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.DedupeInterceptor
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.Serializable

@Serializable
data class BindVehicleRequest(val vin: String)

/** 只提交要改的字段；[plate] 传空串表示清空车牌 */
@Serializable
data class UpdateVehicleRequest(val name: String? = null, val plate: String? = null)

/** 发到车机导航的目的地，坐标为 GCJ-02 */
@Serializable
data class Destination(val name: String, val latitude: Double, val longitude: Double)

/** 车辆接口（无状态）。页面用 [VehicleManager]，不要直接调这里 */
interface VehicleRepository {
    suspend fun vehicles(): AppResult<List<Vehicle>>
    suspend fun bind(vin: String): AppResult<Vehicle>
    suspend fun update(vin: String, request: UpdateVehicleRequest): AppResult<Vehicle>
    suspend fun unbind(vin: String): AppResult<Boolean>
    /** [fresh] 见 [DedupeInterceptor.FRESH]：刚执行完指令、收到车况推送时用 */
    suspend fun status(vin: String, fresh: Boolean = false): AppResult<VehicleStatus>
    /** [id] 是手机生成的幂等键，[commandResult] 也能用它查；服务端对同一个 [id] 只执行一次 */
    suspend fun sendCommand(vin: String, id: String, request: ControlRequest): AppResult<CommandTicket>
    /** 服务端没有收到过这条指令时返回错误码 40401 */
    suspend fun commandResult(vin: String, id: String): AppResult<CommandTicket>
    /** 车机收到后弹出提示，由车上的人决定要不要开始导航 */
    suspend fun sendDestination(vin: String, destination: Destination): AppResult<Unit>
    suspend fun chargeSettings(vin: String): AppResult<ChargeSettings>
    suspend fun saveChargeSettings(vin: String, settings: ChargeSettings): AppResult<ChargeSettings>
    /** 控车记录，新的在前，包含其他手机和助手下发的 */
    suspend fun commandRecords(vin: String, cursor: String?, size: Int): AppResult<Page<CommandRecord>>
}

class RemoteVehicleRepository(private val http: HttpClient) : VehicleRepository {
    override suspend fun vehicles() = http.get<ApiEnvelope<List<Vehicle>>>("/vehicles").unwrap()
    override suspend fun bind(vin: String) = http.post<ApiEnvelope<Vehicle>>("/vehicles", jsonBody(BindVehicleRequest(vin))).unwrap()
    override suspend fun update(vin: String, request: UpdateVehicleRequest) = http.put<ApiEnvelope<Vehicle>>("/vehicles/$vin", jsonBody(request)).unwrap()
    override suspend fun unbind(vin: String) = http.delete<ApiEnvelope<Boolean>>("/vehicles/$vin").unwrap()
    override suspend fun status(vin: String, fresh: Boolean) =
        http.get<ApiEnvelope<VehicleStatus>>("/vehicles/$vin/status", headers = if (fresh) DedupeInterceptor.FRESH else emptyMap()).unwrap()
    override suspend fun sendCommand(vin: String, id: String, request: ControlRequest) =
        http.post<ApiEnvelope<CommandTicket>>("/vehicles/$vin/commands", jsonBody(request), headers = mapOf(IDEMPOTENCY_KEY_HEADER to id)).unwrap()
    override suspend fun commandResult(vin: String, id: String) =
        http.get<ApiEnvelope<CommandTicket>>("/vehicles/$vin/commands/$id").unwrap()
    override suspend fun sendDestination(vin: String, destination: Destination) =
        http.post<ApiEnvelope<Boolean>>("/vehicles/$vin/destinations", jsonBody(destination)).unwrap().map { }
    override suspend fun chargeSettings(vin: String) = http.get<ApiEnvelope<ChargeSettings>>("/vehicles/$vin/charge-settings").unwrap()
    override suspend fun saveChargeSettings(vin: String, settings: ChargeSettings) =
        http.put<ApiEnvelope<ChargeSettings>>("/vehicles/$vin/charge-settings", jsonBody(settings)).unwrap()
    override suspend fun commandRecords(vin: String, cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<CommandRecord>>>("/vehicles/$vin/commands", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }
}
