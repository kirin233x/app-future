package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.util.Formats
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 分区标题：左标题，右「更多 ›」 */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, moreText: String = "更多", onMore: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        if (subtitle != null) Text(subtitle, Modifier.padding(start = 8.dp), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
        Box(Modifier.weight(1f))
        if (onMore != null) {
            Row(Modifier.throttleClick(onClick = onMore), verticalAlignment = Alignment.CenterVertically) {
                Text(moreText, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                AppIcon(AppIcons.ARROW_RIGHT, size = 14.dp, tint = AppColors.textSecondary)
            }
        }
    }
}

/**
 * 价格：¥ 小号、整数大号、小数小号；可选划线原价和积分。金额单位：分。
 */
@Composable
fun PriceText(
    cents: Long,
    modifier: Modifier = Modifier,
    originalCents: Long? = null,
    points: Long? = null,
    size: TextUnit = 18.sp,
    color: Color = AppColors.danger,
) {
    val text = Formats.price(cents, symbol = "")
    val int = text.substringBefore('.')
    val dec = text.substringAfter('.', "")
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text("¥", style = TextStyle(fontSize = size * 0.65f, color = color, fontWeight = FontWeight.Bold))
        Text(int, style = TextStyle(fontSize = size, color = color, fontWeight = FontWeight.Bold))
        if (dec.isNotEmpty()) Text(".$dec", style = TextStyle(fontSize = size * 0.65f, color = color, fontWeight = FontWeight.Bold))
        if (points != null && points > 0) {
            Text(" + ${Formats.count(points)}积分", style = TextStyle(fontSize = size * 0.65f, color = color))
        }
        if (originalCents != null && originalCents > cents) {
            Text(
                Formats.price(originalCents),
                Modifier.padding(start = 6.dp),
                style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary, textDecoration = com.tencent.kuikly.compose.ui.text.style.TextDecoration.LineThrough),
            )
        }
    }
}

/** 通知栏（活动公告、车辆提醒）：可点击、可关闭 */
@Composable
fun NoticeBar(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AppColors.warning,
    icon: IconData = AppIcons.BELL,
    onClick: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusSmall)).background(color.copy(alpha = 0.1f))
            .let { if (onClick != null) it.throttleClick(onClick = onClick) else it }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppIcon(icon, size = 16.dp, tint = color)
        Text(text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = color))
        if (onClose != null) AppIcon(AppIcons.CLOSE, Modifier.clickable(onClick = onClose), size = 14.dp, tint = color)
        else if (onClick != null) AppIcon(AppIcons.ARROW_RIGHT, size = 14.dp, tint = color)
    }
}
