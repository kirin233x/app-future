package com.carai.app.uikit.theme

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.i18n.LocalAppLanguage
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.animation.core.CubicBezierEasing
import com.tencent.kuikly.compose.animation.core.Easing
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.TextUnit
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
    /** 说明、时间等。在页面、卡片、浮层底色上对比度都不低于 4.5:1（`PaletteTest`） */
    val textSecondary: Color,
    /** 品牌色上的文字。危险色、标签色等其他底色上的文字用 [AppColors.on] */
    val textOnBrand: Color,
    val brand: Color,
    val brandSoft: Color,
    val disabled: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val mask: Color,
    /** 菜单、气泡、通知等「浮起来」的面 */
    val floatBg: Color,
    /** Toast / Loading / Snackbar 的深色底，两套主题里都用浅色文字 */
    val inverseBg: Color,
    /** 输入框占位文字、未选中的描边：比 textSecondary 更浅，和已填内容拉开 */
    val textHint: Color,
    /** 控件轨道：开关关闭态、滑块未选段、描边按钮的边框 */
    val track: Color,
) {
    /** 黑白外观：发光、彩色渐变这类装饰用黑白画出来像污渍，要去掉 */
    val monochrome: Boolean get() = brand == textPrimary
}

/** 默认外观是黑白灰：品牌色就是正文的黑（深色下是白），彩色只留给状态（成功 / 警告 / 危险）和图表 */
val LightPalette = AppPalette(
    isDark = false,
    pageBg = Color(0xFFF5F5F6), cardBg = Color.White, subtleBg = Color(0xFFF6F6F7), divider = Color(0xFFEBEBED),
    textPrimary = Color(0xFF18181A), textBody = Color(0xFF3A3A3D), textSecondary = Color(0xFF6B6B70), textOnBrand = Color.White,
    brand = Color(0xFF18181A), brandSoft = Color(0xFFEFEFF1), disabled = Color(0xFFC2C2C7),
    success = Color(0xFF1FA35C), warning = Color(0xFFE08600), danger = Color(0xFFE5484D), mask = Color(0x80000000),
    floatBg = Color.White, inverseBg = Color(0xF5232325),
    textHint = Color(0xFFABABB0), track = Color(0xFFDEDEE1),
)

val DarkPalette = AppPalette(
    isDark = true,
    pageBg = Color(0xFF0E0E0F), cardBg = Color(0xFF1A1A1C), subtleBg = Color(0xFF252527), divider = Color(0xFF2F2F32),
    textPrimary = Color(0xFFF2F2F4), textBody = Color(0xFFD1D1D4), textSecondary = Color(0xFF9B9BA0), textOnBrand = Color(0xFF18181A),
    brand = Color(0xFFF2F2F4), brandSoft = Color(0xFF303033), disabled = Color(0xFF4E4E52),
    success = Color(0xFF2FBF71), warning = Color(0xFFF0A020), danger = Color(0xFFF0605F), mask = Color(0xA0000000),
    floatBg = Color(0xFF2B2B2E), inverseBg = Color(0xFA3E3E42),
    textHint = Color(0xFF6A6A6F), track = Color(0xFF424246),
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
    val floatBg: Color @Composable @ReadOnlyComposable get() = current.floatBg
    val inverseBg: Color @Composable @ReadOnlyComposable get() = current.inverseBg
    val textHint: Color @Composable @ReadOnlyComposable get() = current.textHint
    val track: Color @Composable @ReadOnlyComposable get() = current.track

    /** 放在实底色块上的文字和图标颜色：品牌色用 [textOnBrand]（深色黑白外观下是黑字），红、绿、橙等彩色底一律白字 */
    @Composable
    @ReadOnlyComposable
    fun on(fill: Color): Color = if (fill == current.brand) current.textOnBrand else Color.White
}

/**
 * 尺寸规范。组件和页面只用这里的值，不写魔法数字：
 * - 间距取 4 的倍数：[space1]=4 … [space6]=24
 * - 图标四档：[iconS] 行内辅助、[iconM] 列表 / 按钮、[iconL] 导航栏 / TabBar / 宫格、[iconXL] 空状态
 * - 可点击区域不小于 [touchTarget]
 */
object AppDimens {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp
    val iconS = 16.dp
    val iconM = 20.dp
    val iconL = 24.dp
    val iconXL = 48.dp
    val touchTarget = 44.dp
    val radiusSheet = 24.dp
    val radiusCard = 20.dp
    val radiusBlock = 12.dp
    val radiusSmall = 8.dp
    val pagePadding = 16.dp
    val gap = 12.dp
    val topBarHeight = 48.dp
    val buttonHeight = 46.dp
    val buttonHeightM = 36.dp
    val buttonHeightS = 28.dp
    val tabBarHeight = 56.dp
}

/**
 * 字号规范，已乘以用户的字号档位（ThemeManager.fontScale，封顶 1.3）。
 * 是读取时计算的属性：在 @Composable 里直接用，档位变化会自动重组；不要存进顶层 val。
 */
object AppFonts {
    // 用快照状态而不是 CompositionLocal：TextStyle 常在非 @Composable 的函数里构造
    /** 当前字号倍率；行高等跟随字号的尺寸乘它 */
    var scale by mutableStateOf(1f)
        private set
    private var applied = 1f

    /** 由 [AppTheme] 在组合内容之前写入；用普通变量比较，避免 AppTheme 自己订阅后重复重组 */
    internal fun applyScale(value: Float) {
        if (value == applied) return
        applied = value
        scale = value
    }

    /** 金额、验证码等大号数字 */
    val display: TextUnit get() = (28 * scale).sp
    val title: TextUnit get() = (18 * scale).sp
    val subtitle: TextUnit get() = (16 * scale).sp
    val body: TextUnit get() = (15 * scale).sp
    val caption: TextUnit get() = (13 * scale).sp
    val tiny: TextUnit get() = (11 * scale).sp
}

/** 动效时长（毫秒）与曲线：浮层、切换、按压统一用这里的值 */
object AppMotion {
    /** 是否减弱动效（系统设置或 App 内开关）。为 true 时跳过位移、缩放、循环，直接显示终态 */
    var reduced by mutableStateOf(false)
        internal set

    /** 按压反馈、颜色切换 */
    const val FAST = 150
    /** 弹窗、气泡、Tab 切换 */
    const val NORMAL = 250
    /** 底部面板、抽屉、全屏转场 */
    const val SLOW = 350
    /** 进场：快进慢停 */
    val enter: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** 退场：加速离开 */
    val exit: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    /** 位置 / 大小变化 */
    val standard: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
}

/**
 * 主题根：深浅色、主题包、字号（core 的 ThemeManager）与语言（I18n），并同步状态栏文字颜色。
 * 任何一项变化都会让当前所有页面立即重组，不需要重开页面。
 * BasePage 已自动包裹，页面里无需再调用。
 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark by Kit.core.theme.isDark.collectAsState()
    LaunchedEffect(dark) { Kit.core.system.setStatusBarDarkContent(!dark) }
    val skin by Kit.core.theme.skin.collectAsState()
    val fontScale by Kit.core.theme.fontScale.collectAsState()
    val language by Kit.core.i18n.language.collectAsState()
    AppFonts.applyScale(fontScale)
    // 要在这里读，不能只在 SideEffect 里读：那里读不算用到，开关变了不会重组，已经打开的页面就不会生效
    val reduceMotion = Kit.core.theme.reduceMotion.collectAsState().value
    SideEffect { AppMotion.reduced = reduceMotion }
    val palette = remember(dark, skin) { AppSkins.of(skin).palette(dark) }
    CompositionLocalProvider(LocalAppPalette provides palette, LocalAppLanguage provides language) {
        content()
    }
}
