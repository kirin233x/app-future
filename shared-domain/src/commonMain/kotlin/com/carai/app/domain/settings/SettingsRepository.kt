package com.carai.app.domain.settings

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.boolean
import com.carai.app.core.storage.int
import com.carai.app.core.storage.nullableString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 用户偏好设置（MMKV 持久化 + StateFlow 可观察）。
 * 新增设置项：加一个 delegate 属性；需要 UI 实时响应的再暴露一个 StateFlow。
 */
class SettingsRepository(kv: KeyValueStore) {
    private var onlineModeValue by kv.boolean("genui_online_mode", false)
    private val _onlineMode = MutableStateFlow(onlineModeValue)
    val onlineMode: StateFlow<Boolean> = _onlineMode.asStateFlow()

    /** App 冷启动次数（演示 KV 持久化） */
    var launchCount by kv.int("launch_count", 0)
        private set

    var lastPhone by kv.nullableString("last_login_phone")

    fun setOnlineMode(value: Boolean) {
        onlineModeValue = value
        _onlineMode.value = value
    }

    fun recordLaunch(): Int {
        launchCount += 1
        return launchCount
    }
}
