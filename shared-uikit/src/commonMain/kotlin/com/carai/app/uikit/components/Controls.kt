package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateDpAsState
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Slider
import com.tencent.kuikly.compose.material3.SliderDefaults
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** 开关（随主题着色；[loading] 时显示转圈、不可点，用于开关需要等服务端结果的场景，如「高温保护」） */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false) {
    val offset by animateDpAsState(if (checked) 20.dp else 2.dp)
    val track = when {
        !enabled -> AppColors.disabled
        checked -> AppColors.brand
        else -> AppColors.divider
    }
    Box(
        modifier.width(44.dp).height(26.dp).clip(RoundedCornerShape(13.dp)).background(track)
            .clickable(enabled = enabled && !loading) { onCheckedChange(!checked) },
    ) {
        Box(Modifier.offset(x = offset, y = 2.dp).size(22.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(Modifier.size(12.dp), color = AppColors.brand, strokeWidth = 1.5.dp)
        }
    }
}

/** 设置项：标题 + 描述 + 开关 */
@Composable
fun SwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
            if (description != null) Text(description, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
        }
        AppSwitch(checked, onCheckedChange, enabled = enabled, loading = loading)
    }
}

/**
 * 步进器：空调温度（step 0.5）、购物车数量（step 1）。[format] 控制显示（如 `{ "${it}°C" }`）。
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
    format: (Double) -> String = { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() },
) {
    val canMinus = enabled && value - step >= min - 1e-9
    val canPlus = enabled && value + step <= max + 1e-9
    Row(modifier.height(32.dp).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg), verticalAlignment = Alignment.CenterVertically) {
        StepperButton(AppIcons.MINUS, canMinus) { onValueChange(((value - step) * 100).roundToInt() / 100.0) }
        Text(format(value), Modifier.widthIn(min = 44.dp), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium))
        StepperButton(AppIcons.ADD, canPlus) { onValueChange(((value + step) * 100).roundToInt() / 100.0) }
    }
}

@Composable
private fun StepperButton(icon: IconData, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        AppIcon(icon, size = 18.dp, tint = if (enabled) AppColors.textPrimary else AppColors.disabled)
    }
}

/** 滑块（随主题着色）。[steps] > 0 时离散 */
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        valueRange = range,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = AppColors.brand,
            activeTrackColor = AppColors.brand,
            inactiveTrackColor = AppColors.divider,
        ),
    )
}

/** 评分（只读或可点选，整星） */
@Composable
fun RatingBar(rating: Int, modifier: Modifier = Modifier, max: Int = 5, size: Dp = 20.dp, onRate: ((Int) -> Unit)? = null) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 1..max) {
            val filled = i <= rating
            AppIcon(
                AppIcons.STAR,
                Modifier.clickable(enabled = onRate != null) { onRate?.invoke(i) },
                size = size,
                tint = if (filled) AppColors.warning else AppColors.disabled,
                filled = filled,
            )
        }
    }
}

/**
 * 倒计时按钮（获取验证码）。点击后调用 [onClick]，返回 true 才开始倒计时（请求失败返回 false 可立即重试）。
 */
@Composable
fun CountdownButton(
    modifier: Modifier = Modifier,
    seconds: Int = 60,
    text: String = "获取验证码",
    enabled: Boolean = true,
    onClick: suspend () -> Boolean,
) {
    var remaining by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var trigger by remember { mutableStateOf(0) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        sending = true
        val ok = try { onClick() } finally { sending = false }
        if (!ok) return@LaunchedEffect
        remaining = seconds
        while (remaining > 0) { delay(1000); remaining-- }
    }
    val active = enabled && remaining == 0 && !sending
    Box(
        modifier.height(AppDimens.buttonHeight).clip(RoundedCornerShape(AppDimens.radiusBlock))
            .background(if (active) AppColors.brandSoft else AppColors.subtleBg)
            .throttleClick(enabled = active) { trigger++ }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            when { sending -> "发送中…"; remaining > 0 -> "${remaining}s 后重发"; else -> text },
            style = TextStyle(fontSize = AppFonts.caption, color = if (active) AppColors.brand else AppColors.textSecondary),
        )
    }
}

/**
 * 圆形操作按钮（控车：锁车 / 车窗 / 空调 / 寻车）：图标 + 文字，[active] 高亮，[loading] 显示转圈并禁止重复点击。
 */
@Composable
fun ActionButton(
    icon: IconData,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    loading: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 56.dp,
    onClick: () -> Unit,
) {
    val usable = enabled && !loading
    val bg = when {
        !enabled -> AppColors.subtleBg
        active -> AppColors.brand
        else -> AppColors.cardBg
    }
    val fg = when {
        !enabled -> AppColors.disabled
        active -> AppColors.textOnBrand
        else -> AppColors.textPrimary
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(size).clip(CircleShape).background(bg).throttleClick(enabled = usable, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(size * 0.4f), color = fg, strokeWidth = 2.dp)
            else AppIcon(icon, size = size * 0.45f, tint = fg)
        }
        Text(label, style = TextStyle(fontSize = AppFonts.caption, color = if (enabled) AppColors.textBody else AppColors.disabled))
    }
}
