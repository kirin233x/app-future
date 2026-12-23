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

/** 字号档位。[scale] 为 null 表示跟随系统 */
enum class FontSizeMode(val id: String, val scale: Float?) {
    SYSTEM("system", null),
    SMALL("small", 0.9f),
    STANDARD("standard", 1f),
    LARGE("large", 1.15f),
    XLARGE("xlarge", 1.3f),
    ;

    companion object {
        /** 系统字号可以调到 2 倍以上，固定高度的按钮、导航栏放不下，所以封顶 */
        const val MIN_SCALE = 0.85f
        const val MAX_SCALE = 1.3f

        fun of(id: String?): FontSizeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * 主题状态（纯逻辑）：深浅色、主题包、字号。颜色定义在 uikit 的 AppPalette / AppSkins，UI 通过 `AppColors` 取色。
 * - 用户选择持久化在 KV；SYSTEM 模式下跟随系统
 * - 系统深浅色 / 字号变化由 CoreGraph 的系统状态订阅调用 [onSystemDarkChanged] / [onSystemFontScaleChanged]
 */
class ThemeManager(
    private val kv: KeyValueStore,
    systemDark: Boolean,
    private var systemFontScale: Float = 1f,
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

    private val _skin = MutableStateFlow(kv.getString(KEY_SKIN) ?: DEFAULT_SKIN)
    /** 当前主题包 id；有哪些主题包由 uikit 的 AppSkins 决定，未知 id 在那里回落到默认 */
    val skin: StateFlow<String> = _skin.asStateFlow()

    fun setSkin(id: String) {
        kv.putString(KEY_SKIN, id)
        _skin.value = id
    }

    private val _fontSize = MutableStateFlow(FontSizeMode.of(kv.getString(KEY_FONT)))
    val fontSize: StateFlow<FontSizeMode> = _fontSize.asStateFlow()

    private val _fontScale = MutableStateFlow(resolveFontScale())
    /** 生效的字号倍率，已限制在 [FontSizeMode.MIN_SCALE]..[FontSizeMode.MAX_SCALE] */
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    fun setFontSize(mode: FontSizeMode) {
        kv.putString(KEY_FONT, mode.id)
        _fontSize.value = mode
        _fontScale.value = resolveFontScale()
    }

    fun onSystemFontScaleChanged(scale: Float) {
        if (scale <= 0f) return
        systemFontScale = scale
        _fontScale.value = resolveFontScale()
    }

    private fun resolveFontScale(): Float =
        (_fontSize.value.scale ?: systemFontScale).coerceIn(FontSizeMode.MIN_SCALE, FontSizeMode.MAX_SCALE)

    private var systemReduceMotion = false
    private val _reduceMotion = MutableStateFlow(kv.getBoolean(KEY_MOTION))
    /** 是否减弱动效：系统开了「减弱动态效果」，或用户在 App 内打开。大幅位移、循环、弹跳都要停，只保留淡入淡出 */
    val reduceMotion: StateFlow<Boolean> = _reduceMotion.asStateFlow()

    /** App 内的开关；false = 跟随系统 */
    fun setReduceMotion(on: Boolean) {
        kv.putBoolean(KEY_MOTION, on)
        _reduceMotion.value = on || systemReduceMotion
    }

    fun onSystemReduceMotionChanged(on: Boolean) {
        systemReduceMotion = on
        _reduceMotion.value = on || kv.getBoolean(KEY_MOTION)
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

    companion object {
        const val DEFAULT_SKIN = "default"
        private const val KEY = "theme_mode"
        private const val KEY_SKIN = "theme_skin"
        private const val KEY_FONT = "font_size"
        private const val KEY_MOTION = "reduce_motion"
    }
}
