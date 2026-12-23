package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.InputFilters
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.RepeatMode
import com.tencent.kuikly.compose.animation.core.animateFloat
import com.tencent.kuikly.compose.animation.core.infiniteRepeatable
import com.tencent.kuikly.compose.animation.core.rememberInfiniteTransition
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 分格验证码 / 支付密码。填满时回调 [onComplete]；校验失败把 [error] 设为 true（描红）并清空 [value] 让用户重填。
 * ```
 * CodeInput(code, { code = it; wrong = false }, error = wrong) { verify(it) }
 * ```
 * @param masked 显示圆点（支付密码）
 */
@Composable
fun CodeInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
    error: Boolean = false,
    masked: Boolean = false,
    autoFocus: Boolean = false,
    onComplete: (String) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { requester.requestFocus() }
    Box(modifier.fillMaxWidth().height(BOX_HEIGHT)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            repeat(length) { i ->
                val current = focused && i == value.length.coerceAtMost(length - 1)
                Box(Modifier.weight(1f).height(BOX_HEIGHT).fieldBox(current, error), contentAlignment = Alignment.Center) {
                    val c = value.getOrNull(i)
                    when {
                        c != null && masked -> Box(Modifier.size(10.dp).clip(CircleShape).background(AppColors.textPrimary))
                        c != null -> Text(c.toString(), style = textStyle(AppFonts.title * 1.2f, AppColors.textPrimary, FontWeight.Medium))
                        current -> BlinkingCursor()
                    }
                }
            }
        }
        // 真正的输入框铺在上层但完全透明：粘贴、短信自动填充、长按菜单都走系统能力
        PlainTextField(
            value,
            { raw ->
                val v = InputFilters.digits(raw).take(length)
                if (v != value) { onValueChange(v); if (v.length == length) onComplete(v) }
            },
            Modifier.fillMaxSize().alpha(0.02f),
            style = textStyle(color = Color.Transparent), cursorColor = Color.Transparent,
            keyboardType = KeyboardType.Number, maxLength = length,
            focusRequester = requester, onFocusChange = { focused = it },
        )
    }
}

@Composable
private fun BlinkingCursor() {
    val a by rememberInfiniteTransition().animateFloat(1f, 0f, infiniteRepeatable(tween(500), RepeatMode.Reverse))
    Box(Modifier.width(2.dp).height(AppDimens.iconL).alpha(a).background(AppColors.brand))
}

private val BOX_HEIGHT = 52.dp

/**
 * 金额输入：大号数字，自动限制两位小数。[value] 是「元」的文本，提交时用 `Money.yuanToCents(value)` 转成分。
 * `AmountField(amount, { amount = it }, helper = "可用余额 ¥128.00", error = if (over) "超出余额" else null)`
 */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "0.00",
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    val line by animateColorAsState(when { error != null -> AppColors.danger; focused -> AppColors.brand; else -> AppColors.divider }, tween(AppMotion.FAST))
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).plainClick(enabled) { requester.requestFocus() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
        ) {
            Text("¥", style = textStyle(AppFonts.display, AppColors.textPrimary, FontWeight.Bold))
            PlainTextField(
                value, { onValueChange(InputFilters.decimal(it)) }, Modifier.weight(1f), placeholder,
                style = textStyle(AppFonts.display, AppColors.textPrimary, FontWeight.Bold),
                keyboardType = KeyboardType.Decimal, maxLength = 11, enabled = enabled,
                focusRequester = requester, onFocusChange = { focused = it },
            )
            if (focused && value.isNotEmpty()) ClearIcon { onValueChange("") }
            trailing?.invoke()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        FieldMessage(error, helper, Modifier.padding(top = AppDimens.space1))
    }
}
