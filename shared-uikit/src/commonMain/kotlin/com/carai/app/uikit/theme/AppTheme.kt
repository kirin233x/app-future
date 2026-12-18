package com.carai.app.uikit.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 一套主题的全部语义色。新增颜色：这里加字段 → Light/Dark 两套都填 → [AppColors] 加 getter */
@Immutable
data class AppPalette(
    val isDark: Boolean,
    val pageBg: Color,
    val cardBg: Color,
    val subtleBg: Color,
    val divider: Color,
    val textPrimary: Color,
    val textBody: Color,
    val textSecondary: Color,
    val textOnBrand: Color,
    val brand: Color,
    val brandSoft: Color,
    val disabled: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val mask: Color,
)

val LightPalette = AppPalette(
    isDark = false,
    pageBg = Color(0xFFF3F5F9), cardBg = Color.White, subtleBg = Color(0xFFF6F7FA), divider = Color(0xFFEDEFF3),
    textPrimary = Color(0xFF1A1D23), textBody = Color(0xFF3A3F47), textSecondary = Color(0xFF8A8F99), textOnBrand = Color.White,
    brand = Color(0xFF2F6BFF), brandSoft = Color(0xFFEAF0FF), disabled = Color(0xFFB8C2D6),
    success = Color(0xFF1FA35C), warning = Color(0xFFE08600), danger = Color(0xFFE5484D), mask = Color(0x80000000),
)

val DarkPalette = AppPalette(
    isDark = true,
    pageBg = Color(0xFF0F1115), cardBg = Color(0xFF1A1D23), subtleBg = Color(0xFF242830), divider = Color(0xFF2C3038),
    textPrimary = Color(0xFFF2F3F5), textBody = Color(0xFFD0D3D9), textSecondary = Color(0xFF8A8F99), textOnBrand = Color.White,
    brand = Color(0xFF4D82FF), brandSoft = Color(0xFF1E2A47), disabled = Color(0xFF4A5060),
    success = Color(0xFF2FBF71), warning = Color(0xFFF0A020), danger = Color(0xFFF0605F), mask = Color(0xA0000000),
)

val LocalAppPalette = staticCompositionLocalOf { LightPalette }

/**
 * 当前主题的颜色（必须在 @Composable 里读取，深浅色切换自动重组）：
 * `Modifier.background(AppColors.pageBg)`
 */
object AppColors {
    val current: AppPalette @Composable @ReadOnlyComposable get() = LocalAppPalette.current
    val isDark: Boolean @Composable @ReadOnlyComposable get() = current.isDark
    val pageBg: Color @Composable @ReadOnlyComposable get() = current.pageBg
    val cardBg: Color @Composable @ReadOnlyComposable get() = current.cardBg
    val subtleBg: Color @Composable @ReadOnlyComposable get() = current.subtleBg
    val divider: Color @Composable @ReadOnlyComposable get() = current.divider
    val textPrimary: Color @Composable @ReadOnlyComposable get() = current.textPrimary
    val textBody: Color @Composable @ReadOnlyComposable get() = current.textBody
    val textSecondary: Color @Composable @ReadOnlyComposable get() = current.textSecondary
    val textOnBrand: Color @Composable @ReadOnlyComposable get() = current.textOnBrand
    val brand: Color @Composable @ReadOnlyComposable get() = current.brand
    val brandSoft: Color @Composable @ReadOnlyComposable get() = current.brandSoft
    val disabled: Color @Composable @ReadOnlyComposable get() = current.disabled
    val success: Color @Composable @ReadOnlyComposable get() = current.success
    val warning: Color @Composable @ReadOnlyComposable get() = current.warning
    val danger: Color @Composable @ReadOnlyComposable get() = current.danger
    val mask: Color @Composable @ReadOnlyComposable get() = current.mask
}

object AppDimens {
    val radiusCard = 16.dp
    val radiusBlock = 12.dp
    val radiusSmall = 8.dp
    val pagePadding = 16.dp
    val gap = 12.dp
    val topBarHeight = 48.dp
    val buttonHeight = 46.dp
    val tabBarHeight = 56.dp
}

object AppFonts {
    val title = 18.sp
    val subtitle = 16.sp
    val body = 15.sp
    val caption = 13.sp
    val tiny = 11.sp
}

/**
 * 主题根：跟随 core 的 ThemeManager（跟随系统 / 浅色 / 深色），并同步状态栏文字颜色。
 * BasePage 已自动包裹，页面里无需再调用。
 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark by Kit.core.theme.isDark.collectAsState()
    LaunchedEffect(dark) { Kit.core.system.setStatusBarDarkContent(!dark) }
    CompositionLocalProvider(LocalAppPalette provides if (dark) DarkPalette else LightPalette) {
        content()
    }
}
