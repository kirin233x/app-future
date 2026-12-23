package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import com.carai.app.core.util.Formats
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.buildAnnotatedString
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.text.withStyle
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 价格：¥ 与小数小号、整数大号，基线对齐；可选积分和划线原价。金额单位：分。
 * ```
 * PriceText(129_900, originalCents = 159_900)
 * ```
 */
@Composable
fun PriceText(
    cents: Long,
    modifier: Modifier = Modifier,
    originalCents: Long? = null,
    points: Long? = null,
    size: TextUnit = AppFonts.title,
    color: Color = AppColors.danger,
) {
    val text = Formats.price(cents, symbol = "")
    val int = text.substringBefore('.')
    val dec = text.substringAfter('.', "")
    val small = size * 0.65f
    // 大小字混排必须放在同一个 Text 里：Kuikly 的 Text 不提供基线，分开摆无法对齐
    val content = buildAnnotatedString {
        withStyle(SpanStyle(fontSize = small, fontWeight = FontWeight.Bold)) { append("¥") }
        withStyle(SpanStyle(fontSize = size, fontWeight = FontWeight.Bold)) { append(int) }
        if (dec.isNotEmpty()) withStyle(SpanStyle(fontSize = small, fontWeight = FontWeight.Bold)) { append(".$dec") }
        if (points != null && points > 0) withStyle(SpanStyle(fontSize = small)) { append(" + ${UiStrings.now.points(Formats.count(points))}") }
        if (originalCents != null && originalCents > cents) {
            append(" ")
            withStyle(SpanStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary, textDecoration = TextDecoration.LineThrough)) { append(Formats.price(originalCents)) }
        }
    }
    Text(content, modifier, color = color, fontSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
