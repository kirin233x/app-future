package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.CheckRole
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.a11yState
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.touchTarget
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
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
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.lerp
import com.tencent.kuikly.compose.ui.semantics.clearAndSetSemantics
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 开关（随主题着色；[loading] 时显示转圈、不可点，用于开关需要等服务端结果的场景，如「高温保护」）。
 * [label] 是读屏时的名称，文字和开关分开放时要传；整行都能点的用 [SwitchItem]
 */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, label: String? = null) {
    val p by animateFloatAsState(if (checked) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    Box(
        modifier.a11yState(onOffText(checked), enabled, loading, label).touchTarget { plainClick(enabled = enabled && !loading, CheckRole) { onCheckedChange(!checked) } }.alpha(if (enabled) 1f else DISABLED_ALPHA)
            .width(46.dp).height(28.dp).clip(CircleShape).background(lerp(AppColors.track, AppColors.brand, p)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset { IntOffset((3.dp + 18.dp * p).roundToPx(), 0) }.size(22.dp).clip(CircleShape).background(lerp(Color.White, AppColors.textOnBrand, p)),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(14.dp), color = AppColors.brand, strokeWidth = 1.5.dp)
        }
    }
}

/** 设置项：标题 + 描述 + 开关，点整行都能切换 */
@Composable
fun SwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().a11yState(onOffText(checked), enabled, loading).plainClick(enabled = enabled && !loading, CheckRole) { onCheckedChange(!checked) }.padding(vertical = AppDimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            Text(title, style = textStyle(AppFonts.body, if (enabled) AppColors.textPrimary else AppColors.disabled))
            if (description != null) Text(description, style = textStyle(AppFonts.caption, if (enabled) AppColors.textSecondary else AppColors.disabled))
        }
        // 整行已经能读能点，开关本身不再单独读
        Box(Modifier.clearAndSetSemantics { }) { AppSwitch(checked, onCheckedChange, enabled = enabled, loading = loading) }
    }
}

private fun onOffText(on: Boolean) = if (on) i18n("common_on") else i18n("common_off")

/**
 * 状态按钮：按下保持选中（座椅加热、收藏、免打扰）。与 [AppSwitch] 的区别是它本身就是一个带文字的按钮，适合并排放。
 * `AppToggleButton("座椅加热", on, { on = it }, icon = AppIcons.HEAT)`
 */
@Composable
fun AppToggleButton(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: IconData? = null,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(if (checked) AppColors.brand else AppColors.subtleBg, tween(AppMotion.FAST))
    val fg by animateColorAsState(if (checked) AppColors.textOnBrand else AppColors.textBody, tween(AppMotion.FAST))
    Row(
        modifier.a11y(state = onOffText(checked)).pressable(enabled, throttleMs = 0, role = CheckRole) { onCheckedChange(!checked) }.alpha(if (enabled) 1f else DISABLED_ALPHA)
            .height(AppDimens.buttonHeightM).clip(CircleShape).background(bg).padding(horizontal = AppDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space1, Alignment.CenterHorizontally),
    ) {
        if (icon != null) AppIcon(icon, size = AppDimens.iconS, tint = fg, filled = checked)
        if (text.isNotEmpty()) Text(text, maxLines = 1, style = textStyle(AppFonts.caption, fg, FontWeight.Medium))
    }
}
