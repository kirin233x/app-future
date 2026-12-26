package com.carai.app.core.bridge

import com.carai.app.core.biometric.DeviceKeyErrors
import com.carai.app.core.biometric.DeviceKeyService
import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.result.AppResult

/** 设备密钥（KRDeviceKeyModule，异步单次）。协议见 docs/modules/bridge.md */
class NativeDeviceKeyService(private val channel: NativeChannel) : DeviceKeyService {
    override suspend fun create(alias: String): AppResult<String> = text("create", "publicKey", "alias" to alias)

    override suspend fun sign(alias: String, data: String, reason: String): AppResult<String> =
        text("sign", "signature", "alias" to alias, "data" to data, "reason" to reason)

    override fun remove(alias: String) = channel.post(M.DEVICE_KEY, "remove", nativeArgs("alias" to alias))

    /** 签名要等用户按指纹，不设超时 */
    private suspend fun text(method: String, field: String, vararg args: Pair<String, Any?>): AppResult<String> {
        val r = channel.await(M.DEVICE_KEY, method, nativeArgs(*args))
        return if (r.ok) AppResult.Success(r.str(field)) else AppResult.Failure(DeviceKeyErrors.of(r.code, r.message))
    }
}
