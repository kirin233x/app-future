package com.carai.app.core.theme

import com.carai.app.core.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色"),
    ;

    companion object {
        fun of(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * 深浅色主题状态（纯逻辑）。颜色定义在 uikit 的 AppPalette，UI 通过 `LocalAppColors` 取色。
 * - 用户选择持久化在 KV；SYSTEM 模式下跟随 [systemDark]
 * - 系统深浅色变化时宿主调用 [onSystemDarkChanged]（Kuikly 页面在创建 / 回到前台时刷新）
 */
class ThemeManager(
    private val kv: KeyValueStore,
    systemDark: Boolean,
) {
    private var systemIsDark = systemDark
    private val _mode = MutableStateFlow(ThemeMode.of(kv.getString(KEY)))
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    private val _isDark = MutableStateFlow(resolve())
    /** 当前是否深色（UI 观察这个） */
    val isDark: StateFlow<Boolean> = _isDark.asStateFlow()

    fun setMode(mode: ThemeMode) {
        kv.putString(KEY, mode.id)
        _mode.value = mode
        _isDark.value = resolve()
    }

    fun onSystemDarkChanged(dark: Boolean) {
        systemIsDark = dark
        _isDark.value = resolve()
    }

    private fun resolve(): Boolean = when (_mode.value) {
        ThemeMode.SYSTEM -> systemIsDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    private companion object {
        const val KEY = "theme_mode"
    }
}
