package com.carai.app.core.bridge

import com.carai.app.core.biometric.DeviceKeyErrors
import com.carai.app.core.biometric.DeviceKeyService
import com.carai.app.core.bridge.protocol.DeviceKeyProtocol
import com.carai.app.core.bridge.protocol.NativeException
import com.carai.app.core.result.AppResult

/** 设备密钥（KRDeviceKeyModule，异步单次）。协议见 docs/modules/bridge.md */
class NativeDeviceKeyService(private val channel: NativeChannel) : DeviceKeyService {
    override suspend fun create(alias: String): AppResult<String> = text { DeviceKeyProtocol.create(channel, alias).publicKey }

    override suspend fun sign(alias: String, data: String, reason: String): AppResult<String> =
        text { DeviceKeyProtocol.sign(channel, alias, data, reason).signature }

    override fun remove(alias: String) = DeviceKeyProtocol.remove(channel, alias)

    /** 签名要等用户按指纹，不设超时 */
    private suspend fun text(call: suspend () -> String): AppResult<String> =
        try { AppResult.Success(call()) } catch (e: NativeException) { AppResult.Failure(DeviceKeyErrors.of(e.code, e.message.orEmpty())) }
}
