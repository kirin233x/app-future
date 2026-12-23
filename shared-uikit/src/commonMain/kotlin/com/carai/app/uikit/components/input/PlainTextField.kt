package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.uikit.components.overlay.reportKeyboard
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.extension.placeHolder
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.foundation.text.KeyboardActions
import com.tencent.kuikly.compose.foundation.text.KeyboardOptions
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.focus.onFocusChanged
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.SolidColor
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.input.ImeAction
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.core.views.LengthLimitType

/**
 * 没有边框和底色的输入框，是所有输入类组件的唯一底层（键盘、长度限制、占位文字、焦点都在这里处理）。
 * 页面一般用 [AppTextField] / [FormTextItem]；只有自己画外框时才直接用它。
 *
 * 占位文字用原生的 placeholder：与光标、正文同一条基线，不会错位。
 * @param onFocusChange 只在焦点真的变化时回调（首次组合不回调）
 * @param onImeAction 键盘右下角按钮；不传则收起键盘 / 跳到下一项
 */
@Composable
fun PlainTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    style: TextStyle = textStyle(),
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    maxLength: Int = Int.MAX_VALUE,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    cursorColor: Color = AppColors.brand,
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val focused = remember { booleanArrayOf(false) }
    val onIme by rememberUpdatedState(onImeAction)
    val ime by rememberUpdatedState(imeAction)
    val actions = remember { KeyboardActions { onIme?.invoke() ?: defaultKeyboardAction(ime) } }
    // Kuikly 用空格测行高，比中文实际需要的矮：字顶会被裁掉且整体偏高。给足高度后由原生垂直居中
    val minHeight = with(LocalDensity.current) { (style.fontSize * 1.75f).toDp() }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.let { if (singleLine) it.heightIn(min = minHeight) else it }
            .placeHolder(placeholder, AppColors.textHint)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { if (it.isFocused != focused[0]) { focused[0] = it.isFocused; onFocusChange(it.isFocused) } }
            .let { if (maxLength < Int.MAX_VALUE) it.maxLength(maxLength, LengthLimitType.CHARACTER) else it }
            .reportKeyboard(),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = style,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = if (singleLine) imeAction else ImeAction.Default),
        keyboardActions = if (singleLine) actions else KeyboardActions.Default,
        singleLine = singleLine,
        cursorBrush = SolidColor(cursorColor),
    )
}
