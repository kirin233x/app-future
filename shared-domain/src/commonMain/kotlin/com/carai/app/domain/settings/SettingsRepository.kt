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

    private var cloudAssistantValue by kv.boolean("assistant_cloud", true)
    private val _cloudAssistant = MutableStateFlow(cloudAssistantValue)
    /** 助手拿不准时是否把问题发给云端大模型；关闭后只用手机上的模型 */
    val cloudAssistant: StateFlow<Boolean> = _cloudAssistant.asStateFlow()

    fun setCloudAssistant(value: Boolean) {
        cloudAssistantValue = value
        _cloudAssistant.value = value
    }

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
