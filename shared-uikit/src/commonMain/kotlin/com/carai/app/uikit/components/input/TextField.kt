package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.tapToFocus
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Shape
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.input.ImeAction
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 输入框外框：聚焦描品牌色，出错描红色 */
@Composable
internal fun Modifier.fieldBox(focused: Boolean, error: Boolean, shape: Shape = RoundedCornerShape(AppDimens.radiusBlock)): Modifier {
    val line by animateColorAsState(
        when { error -> AppColors.danger; focused -> AppColors.brand; else -> Color.Transparent },
        tween(AppMotion.FAST),
    )
    return clip(shape).background(AppColors.subtleBg).border(1.dp, line, shape)
}

/**
 * 单行输入框。表单页（标签在左的列表样式）用 [FormTextItem]，这里是独立的「盒子」样式。
 * ```
 * AppTextField(phone, { phone = InputFilters.digits(it) }, "请输入手机号", label = "手机号", keyboardType = KeyboardType.Phone, maxLength = 11, error = phoneError)
 * ```
 * @param label 上方标题；[required] 时带红色星号
 * @param prefix 固定前缀文字（+86、¥、https://），[suffix] 同理放在右侧（元、公里）
 * @param clearable 聚焦且有内容时显示清除按钮
 * @param password 密码：默认遮挡，右侧眼睛切换可见
 * @param error 不为 null 时描红并在下方显示；优先于 [helper]
 * @param showCount 右下角显示字数（需要 [maxLength]）
 * @param trailing 右侧自定义内容（发送验证码、扫码图标）
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    maxLength: Int = Int.MAX_VALUE,
    label: String? = null,
    required: Boolean = false,
    icon: IconData? = null,
    prefix: String? = null,
    suffix: String? = null,
    clearable: Boolean = true,
    password: Boolean = false,
    error: String? = null,
    helper: String? = null,
    showCount: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    onFocusChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    Column(modifier.alpha(if (enabled) 1f else DISABLED_ALPHA)) {
        if (label != null) FieldLabel(label, required, Modifier.padding(bottom = AppDimens.space2))
        Row(
            Modifier.fillMaxWidth().height(AppDimens.buttonHeight).fieldBox(focused, error != null)
                .tapToFocus(enabled = enabled && !readOnly) { focusRequester.requestFocus() }
                .padding(horizontal = AppDimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
        ) {
            if (icon != null) AppIcon(icon, size = AppDimens.iconM, tint = if (focused) AppColors.brand else AppColors.textSecondary)
            if (prefix != null) {
                Text(prefix, style = textStyle(color = AppColors.textBody))
                Box(Modifier.width(1.dp).height(AppDimens.iconS).background(AppColors.track))
            }
            PlainTextField(
                value, onValueChange, Modifier.weight(1f), placeholder,
                // Text 类型不会覆盖原生的密码状态，切回明文必须显式指定 Ascii
                keyboardType = if (password) (if (revealed) KeyboardType.Ascii else KeyboardType.Password) else keyboardType,
                imeAction = imeAction, onImeAction = onImeAction, maxLength = maxLength, enabled = enabled, readOnly = readOnly,
                focusRequester = focusRequester, onFocusChange = { focused = it; onFocusChange(it) },
            )
            if (clearable && focused && value.isNotEmpty() && enabled && !readOnly) ClearIcon { onValueChange("") }
            if (password) AppIcon(if (revealed) AppIcons.EYE else AppIcons.EYE_OFF, Modifier.a11y(if (revealed) i18n("ui_hide_password") else i18n("ui_show_password")).plainClick { revealed = !revealed }, tint = AppColors.textSecondary)
            if (suffix != null) Text(suffix, style = textStyle(color = AppColors.textSecondary))
            trailing?.invoke()
        }
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) { FieldMessage(error, helper) }
            if (showCount && maxLength < Int.MAX_VALUE) FieldCount(value.length, maxLength, Modifier.padding(top = AppDimens.space1))
        }
    }
}

@Composable
internal fun FieldLabel(text: String, required: Boolean, modifier: Modifier = Modifier) {
    Row(modifier) {
        Text(text, style = textStyle(AppFonts.caption, AppColors.textBody, FontWeight.Medium))
        if (required) Text("*", Modifier.padding(start = 2.dp), style = textStyle(AppFonts.caption, AppColors.danger))
    }
}

@Composable
internal fun FieldCount(length: Int, max: Int, modifier: Modifier = Modifier) {
    Text("$length/$max", modifier, style = textStyle(AppFonts.tiny, if (length >= max) AppColors.danger else AppColors.textSecondary))
}

@Composable
internal fun ClearIcon(onClick: () -> Unit) {
    AppIcon(AppIcons.ERROR, Modifier.a11y(i18n("ui_clear")).plainClick(onClick = onClick), size = AppDimens.iconM, tint = AppColors.textHint, filled = true)
}

/**
 * 多行输入（发帖、评论、反馈）。高度随内容从 [minHeight] 长到 [maxHeight]，之后在框内滚动。
 * `AppTextArea(text, { text = it }, "说说你的用车感受", maxLength = 200)`
 */
@Composable
fun AppTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    maxLength: Int = 500,
    minHeight: Dp = 96.dp,
    maxHeight: Dp = 240.dp,
    error: String? = null,
    enabled: Boolean = true,
    showCount: Boolean = true,
    onFocusChange: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA)) {
        Column(Modifier.fillMaxWidth().fieldBox(focused, error != null).tapToFocus(enabled) { requester.requestFocus() }.padding(AppDimens.space3)) {
            PlainTextField(
                value, onValueChange, Modifier.fillMaxWidth().heightIn(min = minHeight, max = maxHeight), placeholder,
                maxLength = maxLength, singleLine = false, enabled = enabled, focusRequester = requester,
                onFocusChange = { focused = it; onFocusChange(it) },
            )
            if (showCount) FieldCount(value.length, maxLength, Modifier.align(Alignment.End).padding(top = AppDimens.space1))
        }
        FieldMessage(error)
    }
}
