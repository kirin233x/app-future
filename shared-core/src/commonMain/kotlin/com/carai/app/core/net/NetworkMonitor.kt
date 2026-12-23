package com.carai.app.core.net

import com.carai.app.core.platform.NetworkType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 网络状态（`core.network`）。值来自原生的系统网络事件，由 CoreGraph 写入。
 *
 * 「在线」只表示系统认为有网，不保证服务器可达：用它决定何时重试、是否显示离线提示，不要用它拦截请求。
 * 首个事件到来之前是 UNKNOWN，按在线处理。
 */
class NetworkMonitor {
    private val _type = MutableStateFlow(NetworkType.UNKNOWN)
    val type: StateFlow<NetworkType> = _type.asStateFlow()

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    val isOnline: Boolean get() = _online.value

    private var actual = NetworkType.UNKNOWN

    /** 是否处于模拟断网（见 [OfflineSimulator]） */
    var simulated: Boolean = false
        private set

    fun simulateOffline(offline: Boolean) {
        simulated = offline
        apply()
    }

    internal fun update(type: NetworkType) {
        actual = type
        apply()
    }

    private fun apply() {
        val type = if (simulated) NetworkType.NONE else actual
        _type.value = type
        _online.value = type.isOnline
    }
}
