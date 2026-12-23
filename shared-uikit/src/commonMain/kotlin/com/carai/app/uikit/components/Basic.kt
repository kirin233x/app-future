package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 白底圆角卡片，可选标题 */
@Composable
fun AppCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(title, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        }
        content()
    }
}

/** 分割线 */
@Composable
fun AppDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(AppColors.divider))
}

/** 列表项：左标题、右值 + 箭头，点击可选 */
@Composable
fun ListItem(title: String, value: String = "", showArrow: Boolean = true, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().height(50.dp).let { if (onClick != null) it.throttleClick(onClick = onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
        if (value.isNotEmpty()) Text(value, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        if (showArrow && onClick != null) {
            AppIcon(AppIcons.ARROW_RIGHT, Modifier.padding(start = 4.dp), size = AppDimens.iconS, tint = AppColors.textSecondary)
        }
    }
}

/** 左右两列的信息行 */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = AppColors.textBody) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(96.dp), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        Text(value, style = TextStyle(fontSize = AppFonts.caption, color = valueColor))
    }
}
