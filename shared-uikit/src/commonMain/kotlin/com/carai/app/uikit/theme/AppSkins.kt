package com.carai.app.uikit.theme

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.theme.ThemeManager
import com.tencent.kuikly.compose.ui.graphics.Color

/**
 * 主题包：在浅色 / 深色基础色板上替换品牌色（需要时用 [adjust] 再改别的）。
 * 成功 / 警告 / 危险色不随主题包变化：它们表达含义，不是装饰。
 *
 * 新增：在 [AppSkins.all] 加一项。浅色品牌色上要放白字，对比度不低于 4.5；深色不低于 3。
 */
class AppSkin(
    val id: String,
    val name: LocalText,
    private val brandLight: Color,
    private val brandDark: Color,
    private val softLight: Color,
    private val softDark: Color,
    private val adjust: (AppPalette) -> AppPalette = { it },
) {
    val preview: Color get() = brandLight

    fun palette(dark: Boolean): AppPalette = adjust(
        if (dark) DarkPalette.copy(brand = brandDark, brandSoft = softDark) else LightPalette.copy(brand = brandLight, brandSoft = softLight),
    )
}

object AppSkins {
    private val Default = AppSkin(
        ThemeManager.DEFAULT_SKIN, text(zh = "默认蓝", en = "Classic Blue"),
        LightPalette.brand, DarkPalette.brand, LightPalette.brandSoft, DarkPalette.brandSoft,
    )
    private val Night = AppSkin(
        "night", text(zh = "极夜蓝", en = "Polar Night"),
        Color(0xFF243B8F), Color(0xFF6E88F0), Color(0xFFE8ECF8), Color(0xFF1C2546),
    ) { if (it.isDark) it.copy(pageBg = Color(0xFF0A0E1C), cardBg = Color(0xFF141A2E), subtleBg = Color(0xFF1D2540), divider = Color(0xFF263050)) else it }
    private val Lava = AppSkin(
        "lava", text(zh = "熔岩橙", en = "Lava Orange"),
        Color(0xFFC8470C), Color(0xFFE8692F), Color(0xFFFDEEE6), Color(0xFF3D2217),
    )
    private val Teal = AppSkin(
        "teal", text(zh = "松石绿", en = "Turquoise"),
        Color(0xFF0B7A70), Color(0xFF1C9E92), Color(0xFFE3F4F2), Color(0xFF14332F),
    )

    val all: List<AppSkin> = listOf(Default, Night, Lava, Teal)

    /** 未知 id（旧版本存下、已下线的主题包）回落到默认 */
    fun of(id: String): AppSkin = all.firstOrNull { it.id == id } ?: Default
}
