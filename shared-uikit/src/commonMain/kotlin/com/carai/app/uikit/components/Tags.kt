package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 小标签（「新品」「官方」「#话题」）：[color] 为文字色，背景取同色 12% 透明度 */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = AppColors.brand, filled: Boolean = true) {
    val m = if (filled) modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.12f))
    else modifier.clip(RoundedCornerShape(4.dp)).border(0.5.dp, color, RoundedCornerShape(4.dp))
    Text(text, m.padding(horizontal = 6.dp, vertical = 2.dp), style = TextStyle(fontSize = AppFonts.tiny, color = color))
}
