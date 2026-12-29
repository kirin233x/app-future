package com.carai.app.android.preview

import com.carai.app.uikit.theme.AppPalette
import com.carai.app.uikit.theme.AppSkins
import com.carai.app.uikit.theme.DarkPalette
import com.carai.app.uikit.theme.LightPalette
import com.tencent.kuikly.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Test

/** 正文、次要文字和所有底色的对比度都要达到 WCAG AA（4.5:1）。占位文字、不可用的文字不在要求里 */
internal class PaletteTest {
    @Test
    fun textIsReadableOnEveryBackground() {
        val low = listOf("浅色" to LightPalette, "深色" to DarkPalette).flatMap { (name, p) ->
            texts(p).flatMap { (text, fg) -> backgrounds(p).map { (bg, color) -> "$name $text/$bg" to contrast(fg, color) } }
        }.filter { it.second < 4.5 }
        assertEquals("", low.joinToString("\n") { (where, ratio) -> "$where ${"%.2f".format(ratio)}" })
    }

    /** 主按钮上的字：每个主题包都要看得清。彩色主题包的深色品牌色更亮，按大字标准 3:1 */
    @Test
    fun primaryButtonIsReadableInEverySkin() {
        val low = AppSkins.all.flatMap { skin ->
            listOf(false to 4.5, true to 3.0).map { (dark, min) -> skin.palette(dark).let { Triple("${skin.id} 深色=$dark", contrast(it.textOnBrand, it.brand), min) } }
        }.filter { (_, ratio, min) -> ratio < min }
        assertEquals("", low.joinToString("\n") { (where, ratio, _) -> "$where ${"%.2f".format(ratio)}" })
    }

    private fun texts(p: AppPalette) = listOf("标题" to p.textPrimary, "正文" to p.textBody, "次要" to p.textSecondary)
    private fun backgrounds(p: AppPalette) = listOf("页面" to p.pageBg, "卡片" to p.cardBg, "浅底" to p.subtleBg, "浮层" to p.floatBg)

    private fun contrast(a: Color, b: Color): Double {
        val (low, high) = listOf(luminance(a), luminance(b)).sorted()
        return (high + 0.05) / (low + 0.05)
    }

    private fun luminance(c: Color): Double {
        fun linear(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)
    }
}
