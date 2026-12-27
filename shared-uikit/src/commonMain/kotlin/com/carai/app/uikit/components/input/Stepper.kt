package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.InputFilters
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.awaitEachGesture
import com.tencent.kuikly.compose.foundation.gestures.awaitFirstDown
import com.tencent.kuikly.compose.foundation.gestures.waitForUpOrCancellation
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToLong

/**
 * 步进器：空调温度（step 0.5）、购物车数量（step 1）。长按连续加减并逐渐加快。
 * `Stepper(count, { count = it }, min = 1.0, max = 99.0)`
 * @param format 显示文字（如 `{ "${it}°C" }`）
 * @param editable 点中间可以直接输入数字，失焦时修正到范围内
 */
@Composable
fun Stepper(
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    min: Double = 0.0,
    max: Double = 99.0,
    step: Double = 1.0,
    enabled: Boolean = true,
    editable: Boolean = false,
    format: (Double) -> String = ::plainNumber,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    // 到边界返回 false，长按随之停止
    fun move(delta: Double): Boolean {
        val next = ((current + delta) * 100).roundToLong() / 100.0
        if (next < min - EPS || next > max + EPS) return false
        change(next)
        return true
    }
    Row(
        modifier.alpha(if (enabled) 1f else DISABLED_ALPHA).height(AppDimens.buttonHeightM)
            .clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperButton(AppIcons.MINUS, i18n("ui_decrease"), enabled && value - step >= min - EPS) { move(-step) }
        Box(Modifier.widthIn(min = 48.dp), contentAlignment = Alignment.Center) {
            if (editable && enabled) StepperInput(value, min, max, onValueChange)
            else Text(format(value), maxLines = 1, style = textStyle(weight = FontWeight.Medium, align = TextAlign.Center))
        }
        StepperButton(AppIcons.ADD, i18n("ui_increase"), enabled && value + step <= max + EPS) { move(step) }
    }
}

@Composable
private fun StepperInput(value: Double, min: Double, max: Double, onValueChange: (Double) -> Unit) {
    // 编辑中允许暂时为空或超范围，失焦才提交
    var draft by remember { mutableStateOf<String?>(null) }
    PlainTextField(
        draft ?: plainNumber(value), { draft = InputFilters.decimal(it) }, Modifier.width(48.dp),
        style = textStyle(weight = FontWeight.Medium, align = TextAlign.Center), keyboardType = KeyboardType.Decimal, maxLength = 6,
        onFocusChange = { focused ->
            if (!focused) { draft?.toDoubleOrNull()?.let { onValueChange(it.coerceIn(min, max)) }; draft = null }
        },
    )
}

@Composable
private fun StepperButton(icon: IconData, label: String, enabled: Boolean, onStep: () -> Boolean) {
    val step by rememberUpdatedState(onStep)
    var pressed by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (pressed) AppColors.track else Color.Transparent, tween(AppMotion.FAST))
    Box(
        Modifier.size(AppDimens.buttonHeightM).a11y(label, state = if (enabled) null else i18n("ui_disabled"), role = Role.Button).background(bg).then(
            if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    try {
                        // 先等松手：短按只走一步；超过阈值进入连发
                        var released = false
                        val up = withTimeoutOrNull(LONG_PRESS_MS) { waitForUpOrCancellation().also { released = true } }
                        if (released) { if (up != null) step(); return@awaitEachGesture }
                        var interval = 160L
                        while (step()) {
                            if (withTimeoutOrNull(interval) { waitForUpOrCancellation(); true } == true) break
                            interval = (interval - 10).coerceAtLeast(50)
                        }
                    } finally {
                        pressed = false
                    }
                }
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(icon, size = AppDimens.iconS, tint = if (enabled) AppColors.textPrimary else AppColors.textHint)
    }
}

private const val LONG_PRESS_MS = 400L
private const val EPS = 1e-9

internal fun plainNumber(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
