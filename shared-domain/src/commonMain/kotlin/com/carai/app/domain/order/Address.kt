package com.carai.app.domain.order

import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import kotlinx.serialization.Serializable

/** 收货地址；[id] 为空表示还没保存 */
@Serializable
data class Address(val id: String = "", val recipient: Recipient = Recipient(), val isDefault: Boolean = false)

/** 地址簿。个人信息只存服务端，不在本地缓存 */
interface AddressRepository {
    /** 默认地址排在最前 */
    suspend fun list(): AppResult<List<Address>>
    /** 新增或修改。设为默认时，服务端取消原来的默认地址 */
    suspend fun save(address: Address): AppResult<Address>
    suspend fun delete(id: String): AppResult<Unit>
}

class RemoteAddressRepository(private val http: HttpClient) : AddressRepository {
    override suspend fun list() = http.get<ApiEnvelope<List<Address>>>("/user/addresses").unwrap()
    override suspend fun save(address: Address) =
        if (address.id.isEmpty()) http.post<ApiEnvelope<Address>>("/user/addresses", jsonBody(address)).unwrap()
        else http.put<ApiEnvelope<Address>>("/user/addresses/${address.id}", jsonBody(address)).unwrap()
    override suspend fun delete(id: String) = http.delete<ApiEnvelope<Boolean>>("/user/addresses/$id").unwrap().map { }
}

/** 保存地址：校验后再提交 */
class SaveAddressUseCase(private val repo: AddressRepository) {
    suspend operator fun invoke(address: Address): AppResult<Address> {
        val r = address.recipient.trimmed()
        r.error()?.let { return AppResult.Failure(AppError.Validation(it)) }
        return repo.save(address.copy(recipient = r))
    }
}
