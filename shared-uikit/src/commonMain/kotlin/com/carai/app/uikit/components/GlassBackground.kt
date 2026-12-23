package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.LiquidGlassStyle
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.liquidGlass
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.BoxShadow
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.utils.PlatformUtils
import com.tencent.kuikly.core.views.BlurView
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.base.Color as KColor

/**
 * 玻璃背后的内容。给内容容器加 [glassBackdrop]，再传给 [GlassBackground]：
 * Android 需要知道模糊的是哪个视图（12 以上由 GPU 模糊，见宿主 GlassBlurView），不传就用不透明底。iOS / 鸿蒙由系统合成，忽略它。
 */
@Stable
class GlassBackdrop {
    internal var ref by mutableStateOf<Int?>(null)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop = remember { GlassBackdrop() }

fun Modifier.glassBackdrop(backdrop: GlassBackdrop): Modifier = nativeRef { backdrop.ref = it.nativeRef }

/**
 * 磨砂玻璃底：投影 + 背景模糊 + 半透明填充 + 边缘高光。铺在悬浮元素（TabBar、浮动工具条）的最底层。
 * - iOS 26+ 直接用系统液态玻璃；其余系统用 Kuikly 的 BlurView。
 * - [blur] = false 时填充自动变厚，仍是干净的浅 / 深色胶囊（低端机、列表里大量使用时）。
 * ```
 * Box(Modifier.size(200.dp, 56.dp)) { GlassBackground(Modifier.fillMaxSize(), cornerRadius = 28.dp, backdrop = backdrop); … }
 * ```
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, cornerRadius: Dp = 28.dp, backdrop: GlassBackdrop? = null, blur: Boolean = true) {
    val dark = AppColors.isDark
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fill = AppColors.cardBg
    if (blur && remember { PlatformUtils.isLiquidGlassSupported() }) {
        // 系统玻璃自带模糊、高光和投影，只补一点主题色，避免 App 主题与系统主题不一致时发灰
        Box(modifier.clip(shape).liquidGlass(LiquidGlassStyle.REGULAR, tintColor = fill.copy(alpha = if (dark) 0.5f else 0.3f), interactive = false))
        return
    }
    val blurred = blur && (backdrop != null || !remember { isAndroid() }) && remember { blurSupported() }
    Box(modifier) {
        GlassShadow(Modifier.fillMaxSize().background(Color.Transparent, shape), dark)
        Box(Modifier.fillMaxSize().clip(shape)) {
            if (blurred) MakeKuiklyComposeNode<BlurView>(
                factory = { BlurView() },
                modifier = Modifier.fillMaxSize(),
                viewUpdate = { v ->
                    v.getViewAttr().run {
                        backgroundColor(KColor.TRANSPARENT)
                        // 半径取中间值，能看出背后的色块在流动；iOS 的模糊自带一层白，深色再低一点避免发灰
                        blurRadius(if (dark) 5f else 6f)
                        backdrop?.ref?.let { targetBlurViewNativeRefs(listOf(it)) }
                    }
                },
            )
            Box(Modifier.fillMaxSize().background(fill.copy(alpha = if (!blurred) 0.96f else if (dark) 0.66f else 0.7f)))
        }
        GlassRim(Modifier.fillMaxSize(), cornerRadius, dark)
    }
}

private fun isAndroid(): Boolean = PagerManager.getCurrentPager().pageData.isAndroid

/** Android 11 及以下没有 GPU 模糊，软件模糊会让滑动掉帧，直接用不透明底 */
private fun blurSupported(): Boolean = !isAndroid() || (PlatformUtils.getOSVersion().toIntOrNull() ?: 0) >= 31

/** 只在轮廓外投影（fill = false）：半透明玻璃下面不能透出阴影本身，Modifier.shadow 做不到 */
@Composable
private fun GlassShadow(modifier: Modifier, dark: Boolean) {
    MakeKuiklyComposeNode<DivView>(
        factory = { DivView() },
        modifier = modifier,
        viewInit = { getViewAttr().setProp(Attr.StyleConst.WRAPPER_BOX_SHADOW_VIEW, 1) },
        viewUpdate = {
            val color = if (dark) KColor(0x66000000L) else KColor(0x261C2B4AL)
            it.getViewAttr().boxShadow(BoxShadow(0f, 8f, 24f, color, fill = false))
        },
    )
}

/** 边缘高光：上亮下暗的细描边，像光从上方照进玻璃边 */
@Composable
private fun GlassRim(modifier: Modifier, cornerRadius: Dp, dark: Boolean) {
    val colors = if (dark) listOf(Color(0x52FFFFFF), Color(0x14FFFFFF), Color(0x24FFFFFF)) else listOf(Color(0xFFFFFFFF), Color(0x66FFFFFF), Color(0xCCFFFFFF))
    Canvas(modifier) {
        val w = 1.dp.toPx()
        val r = minOf(cornerRadius.toPx(), size.height / 2)
        // 浅色页面上白描边看不见，先压一圈极淡的灰边把轮廓交代清楚
        if (!dark) drawRoundRect(Color(0x0F1C2B4A), Offset(w / 4, w / 4), Size(size.width - w / 2, size.height - w / 2), CornerRadius(r, r), style = Stroke(w / 2))
        drawRoundRect(
            Brush.verticalGradient(colors, startY = 0f, endY = size.height),
            Offset(w, w), Size(size.width - w * 2, size.height - w * 2), CornerRadius(r - w, r - w), style = Stroke(w),
        )
    }
}

/**
 * 柔和光斑：中心最亮、向外渐隐的椭圆（Kuikly 没有径向渐变，用同心椭圆叠出来）。用作选中项的光晕、氛围光。
 */
@Composable
fun SoftGlow(color: Color, modifier: Modifier = Modifier, strength: Float = 0.4f) {
    Canvas(modifier) {
        val steps = 28
        val layer = color.copy(alpha = strength / steps * 1.6f)
        for (i in 0 until steps) {
            val k = 1f - i.toFloat() / steps
            // 越靠近中心叠得越密，衰减接近高斯而不是圆锥
            val scale = k * k * 0.35f + k * 0.65f
            val w = size.width * scale
            val h = size.height * scale
            drawOval(layer, Offset((size.width - w) / 2, (size.height - h) / 2), Size(w, h))
        }
    }
}
