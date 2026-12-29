package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11yState
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.lerp
import com.tencent.kuikly.compose.ui.graphics.luminance
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp

/** 按钮层级：一屏最多一个 [Primary]；并排的次要操作用 [Secondary] / [Outline]；卡片里的轻操作用 [Text]；不可恢复的操作用 [Danger] */
enum class ButtonVariant { Primary, Secondary, Outline, Text, Danger }

/** [Large] 页面底部 / 表单提交，[Medium] 卡片内，[Small] 列表行尾 */
enum class ButtonSize { Large, Medium, Small }

private class ButtonMetrics(val height: Dp, val font: TextUnit, val icon: Dp, val padding: Dp, val radius: Dp, val gap: Dp)

private val ButtonSize.metrics: ButtonMetrics
    get() = when (this) {
        ButtonSize.Large -> ButtonMetrics(AppDimens.buttonHeight, AppFonts.subtitle, AppDimens.iconM, AppDimens.space5, AppDimens.radiusBlock, AppDimens.space2)
        ButtonSize.Medium -> ButtonMetrics(AppDimens.buttonHeightM, AppFonts.body, AppDimens.iconS, AppDimens.space4, AppDimens.radiusSmall, AppDimens.space1)
        ButtonSize.Small -> ButtonMetrics(AppDimens.buttonHeightS, AppFonts.caption, 14.dp, AppDimens.space3, AppDimens.radiusSmall, AppDimens.space1)
    }

/** 背景 / 前景 / 描边 */
internal class ButtonColors(val bg: Color, val fg: Color, val border: Color?)

@Composable
internal fun ButtonVariant.colors(): ButtonColors = when (this) {
    ButtonVariant.Primary -> ButtonColors(AppColors.brand, AppColors.textOnBrand, null)
    ButtonVariant.Secondary -> ButtonColors(AppColors.brandSoft, AppColors.brand, null)
    ButtonVariant.Outline -> ButtonColors(Color.Transparent, AppColors.textPrimary, AppColors.track)
    ButtonVariant.Text -> ButtonColors(Color.Transparent, AppColors.brand, null)
    ButtonVariant.Danger -> ButtonColors(AppColors.danger, AppColors.on(AppColors.danger), null)
}

/** 按下时的底色：实底压暗（黑底压不暗，改成提亮），透明底浮出一层淡灰 */
@Composable
internal fun pressedColor(bg: Color, pressed: Boolean): Color {
    val target = when {
        !pressed -> bg
        bg.alpha == 0f -> AppColors.subtleBg
        bg.luminance() < 0.05f -> lerp(bg, Color.White, 0.18f)
        else -> lerp(bg, Color.Black, 0.1f)
    }
    val c by animateColorAsState(target, tween(AppMotion.FAST))
    return c
}

/**
 * 按钮。通栏传 `Modifier.fillMaxWidth()`，并排等宽传 `Modifier.weight(1f)`。
 * ```
 * AppButton("提交预约", Modifier.fillMaxWidth(), loading = submitting) { submit() }
 * AppButton("取消", variant = ButtonVariant.Secondary) { Router.back() }
 * ```
 * @param loading 图标位置换成转圈并禁止点击，颜色不变
 * @param pill 胶囊形
 */
@Composable
fun AppButton(
    text: String,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Large,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: IconData? = null,
    trailingIcon: IconData? = null,
    pill: Boolean = false,
    onClick: () -> Unit,
) {
    val m = size.metrics
    val c = variant.colors()
    val shape = RoundedCornerShape(if (pill) m.height / 2 else m.radius)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        modifier.a11yState(null, enabled, loading).pressable(enabled = enabled && !loading, interactionSource = source, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .height(m.height).clip(shape).background(pressedColor(c.bg, pressed))
            .let { if (c.border != null) it.border(1.dp, c.border, shape) else it }
            .padding(horizontal = m.padding),
        horizontalArrangement = Arrangement.spacedBy(m.gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(m.icon), color = c.fg, strokeWidth = 2.dp)
        else if (icon != null) AppIcon(icon, size = m.icon, tint = c.fg)
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(m.font, c.fg, FontWeight.Medium))
        if (trailingIcon != null) AppIcon(trailingIcon, size = m.icon, tint = c.fg)
    }
}

/**
 * 仅图标的圆形按钮（导航栏、卡片角落、播放控制）。[label] 给读屏用，也说明这个图标是干什么的。
 * `AppIconButton(AppIcons.SHARE, "分享") { share() }`
 */
@Composable
fun AppIconButton(
    icon: IconData,
    label: String,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Text,
    size: ButtonSize = ButtonSize.Large,
    enabled: Boolean = true,
    loading: Boolean = false,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val (box, glyph) = when (size) {
        ButtonSize.Large -> AppDimens.touchTarget to AppDimens.iconL
        ButtonSize.Medium -> AppDimens.buttonHeightM to AppDimens.iconM
        ButtonSize.Small -> AppDimens.buttonHeightS to AppDimens.iconS
    }
    val c = variant.colors()
    val fg = tint ?: if (variant == ButtonVariant.Text) AppColors.textPrimary else c.fg
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier.a11yState(null, enabled, loading, label).pressable(enabled = enabled && !loading, scale = 0.92f, interactionSource = source, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .size(box).clip(CircleShape).background(pressedColor(c.bg, pressed))
            .let { if (c.border != null) it.border(1.dp, c.border, CircleShape) else it },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(glyph), color = fg, strokeWidth = 2.dp)
        else AppIcon(icon, size = glyph, tint = fg)
    }
}
