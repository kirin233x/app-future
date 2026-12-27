package com.carai.app.domain.vehicle

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult

/**
 * 把指令送到车上的一种方式。现在只有云端；以后接蓝牙钥匙这类近场连接时实现这个接口，
 * 登记到 `CarGraph` 的通道列表里（近场放在云端前面），按钮和助手都不用改。
 */
interface CommandChannel {
    /** 固定的名字，会存下来：App 重启后还要回这个通道查结果，不要改 */
    val id: String

    /** 用这个通道需要车有什么授权，没有就不会选它；null 表示不需要 */
    val requires: VehicleAbility?

    /** 现在连不连得上 */
    fun available(vin: String): Boolean

    /**
     * 下发。[id] 是幂等键，换通道重发时不变，车和服务端对同一个 [id] 只执行一次。
     * 错误要分清：**确定没有送出去**返回 [notSent]，会自动换下一个通道；发到一半断开返回 [AppError.Network]，
     * 车可能已经执行了，不会换通道，只会查结果。
     */
    suspend fun send(vin: String, id: String, request: ControlRequest): AppResult<CommandTicket>

    /** 查结果。确定没有收到过时返回错误码 40401 */
    suspend fun result(vin: String, id: String): AppResult<CommandTicket>
}

private const val NOT_SENT = "command_not_sent"

fun notSent(message: String): AppError = AppError.Platform(NOT_SENT, message)

internal val AppError.isNotSent: Boolean get() = this is AppError.Platform && code == NOT_SENT

/** 经过服务端下发，车不在身边也能用 */
internal class CloudChannel(private val repo: VehicleRepository, private val online: () -> Boolean) : CommandChannel {
    override val id = "cloud"
    override val requires: VehicleAbility? = null
    override fun available(vin: String) = online()
    override suspend fun send(vin: String, id: String, request: ControlRequest) = repo.sendCommand(vin, id, request)
    override suspend fun result(vin: String, id: String) = repo.commandResult(vin, id)
}
