package com.carai.app.uikit.motion

import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.wrapContentHeight
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.TextUnit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 翻牌数字：每一位单独上下滚动，像里程表。适合电量、续航、倒计时、金额这类会不断变化的数字。
 * 只需要「从 0 涨到目标值」时用 Statistic（逐帧改文字，位数多时更省节点）。
 * ```
 * RollingText("486")          // 传格式化好的文字，非数字字符原样显示
 * ```
 */
@Composable
fun RollingText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = AppFonts.display,
    color: Color = AppColors.textPrimary,
    weight: FontWeight = FontWeight.Bold,
) {
    val line = with(LocalDensity.current) { (size * 1.3f).toDp() }
    val style = TextStyle(fontSize = size, color = color, fontWeight = weight, lineHeight = size * 1.3f, textAlign = TextAlign.Center)
    Row(modifier.height(line), verticalAlignment = Alignment.CenterVertically) {
        // 从右往左编号：123 → 1123 时个位还是个位，不会整排重滚
        text.forEachIndexed { i, c ->
            androidx.compose.runtime.key(text.length - i) {
                if (c.isDigit()) Digit(c - '0', style, line.value) else Text(c.toString(), style = style, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Digit(value: Int, style: TextStyle, line: Float) {
    var shown by remember { mutableStateOf(if (AppMotion.reduced) value else 0) }
    LaunchedEffect(value) { shown = value }
    val digit = shown
    Box(Modifier.height(line.dp).clipToBounds()) {
        Column(
            Modifier.wrapContentHeight(Alignment.Top, unbounded = true).then(rememberNativeMotion(digit, MotionCurve.Smooth.withDuration(600)))
                .graphicsLayer { translationY = -digit * line.dp.toPx() },
        ) {
            for (d in 0..9) Box(Modifier.height(line.dp), contentAlignment = Alignment.Center) { Text(d.toString(), style = style, maxLines = 1) }
        }
    }
}
