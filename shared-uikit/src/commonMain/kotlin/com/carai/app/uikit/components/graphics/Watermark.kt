package com.carai.app.uikit.components.graphics

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.draw.rotate
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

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
    color: Color = AppColors.textPrimary.copy(alpha = 0.1f),
    angle: Float = -20f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.clipToBounds()) {
        content()
        BoxWithConstraints(Modifier.matchParentSize()) {
            // 每个水印是一个原生文本，限制数量避免超长页面创建几百个
            val columns = ceil(maxWidth / cell.first).toInt().coerceIn(1, 6)
            val rows = ceil(maxHeight / cell.second).toInt().coerceIn(1, 20)
            val style = TextStyle(fontSize = AppFonts.caption, color = color)
            Layout(content = { repeat(rows * (columns + 1)) { Text(text, Modifier.rotate(angle), maxLines = 1, style = style) } }) { measurables, constraints ->
                val texts = measurables.map { it.measure(Constraints()) }
                val cw = cell.first.toPx()
                val ch = cell.second.toPx()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    texts.forEachIndexed { i, t ->
                        val row = i / (columns + 1)
                        // 隔行错开半格，截图裁掉一角时仍能留下完整水印
                        val x = cw * (i % (columns + 1) + if (row % 2 == 0) 0.5f else 0f)
                        t.place((x - t.width / 2f).roundToInt(), (ch * (row + 0.5f) - t.height / 2f).roundToInt())
                    }
                }
            }
        }
    }
}
