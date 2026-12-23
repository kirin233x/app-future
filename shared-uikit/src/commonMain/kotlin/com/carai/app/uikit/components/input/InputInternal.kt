package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.AnimatedVisibility
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.animation.expandVertically
import com.tencent.kuikly.compose.animation.fadeIn
import com.tencent.kuikly.compose.animation.fadeOut
import com.tencent.kuikly.compose.animation.shrinkVertically
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.TextUnit

/** 输入类组件内部共用的小件 */
@Composable
internal fun textStyle(
    size: TextUnit = AppFonts.body,
    color: Color = AppColors.textPrimary,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Unspecified,
): TextStyle = TextStyle(fontSize = size, color = color, fontWeight = weight, textAlign = align)

/** 输入框 / 表单项下方的提示：有 [error] 显示红字，否则显示 [helper]；出现和消失带展开动画 */
@Composable
internal fun FieldMessage(error: String?, helper: String? = null, modifier: Modifier = Modifier) {
    val text = error ?: helper
    // 退场期间继续显示最后一次的内容
    val last = remember { arrayOf("", "") }
    if (text != null) { last[0] = text; last[1] = if (error != null) "e" else "" }
    AnimatedVisibility(
        visible = text != null,
        enter = expandVertically(tween(AppMotion.FAST)) + fadeIn(tween(AppMotion.FAST)),
        exit = shrinkVertically(tween(AppMotion.FAST)) + fadeOut(tween(AppMotion.FAST)),
    ) {
        Text(last[0], modifier.padding(top = AppDimens.space1), style = textStyle(AppFonts.caption, if (last[1] == "e") AppColors.danger else AppColors.textSecondary))
    }
}

internal const val DISABLED_ALPHA = 0.4f
