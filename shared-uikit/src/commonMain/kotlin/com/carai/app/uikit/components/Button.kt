package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 主按钮。[loading] 时显示转圈并禁用点击 */
@Composable
fun AppButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    secondary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val active = enabled && !loading
    val bg = when {
        !active -> AppColors.disabled
        secondary -> AppColors.brandSoft
        danger -> AppColors.danger
        else -> AppColors.brand
    }
    val fg = if (secondary && active) AppColors.brand else AppColors.textOnBrand
    Row(
        modifier.height(AppDimens.buttonHeight).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(bg)
            .throttleClick(enabled = active) { onClick() }.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
            Box(Modifier.width(8.dp))
        }
        Text(text, style = TextStyle(fontSize = AppFonts.body, color = fg, fontWeight = FontWeight.Medium))
    }
}
