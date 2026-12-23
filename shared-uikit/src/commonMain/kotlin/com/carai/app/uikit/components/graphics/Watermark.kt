package com.carai.app.uikit.components.graphics

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.requiredSize
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.draw.rotate
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * 文字水印：盖在内容上层、不拦截点击，用于合同、行驶证等敏感内容。
 * ```
 * Watermark("张三 8000") { ContractContent() }
 * ```
 * @param cell 一个水印占的格子大小，决定疏密
 */
@Composable
fun Watermark(
    text: String,
    modifier: Modifier = Modifier,
    cell: Pair<Dp, Dp> = 140.dp to 88.dp,
    color: Color = AppColors.textPrimary.copy(alpha = 0.08f),
    angle: Float = -20f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.clipToBounds()) {
        content()
        BoxWithConstraints(Modifier.matchParentSize()) {
            // 每个水印是一个原生文本，限制数量避免超长页面创建几百个
            val columns = ceil(maxWidth / cell.first).toInt().coerceIn(1, 6)
            val rows = ceil(maxHeight / cell.second).toInt().coerceIn(1, 20)
            Column {
                repeat(rows) { r ->
                    // 隔行错开半格，截图裁掉一角时仍能留下完整水印
                    Row(Modifier.offset(x = if (r % 2 == 1) -cell.first / 2 else 0.dp)) {
                        repeat(columns + r % 2) {
                            Box(Modifier.requiredSize(cell.first, cell.second), contentAlignment = Alignment.Center) {
                                Text(text, Modifier.rotate(angle), maxLines = 1, style = TextStyle(fontSize = AppFonts.caption, color = color))
                            }
                        }
                    }
                }
            }
        }
    }
}
