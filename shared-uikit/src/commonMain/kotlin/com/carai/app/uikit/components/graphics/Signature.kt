package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.awaitEachGesture
import com.tencent.kuikly.compose.foundation.gestures.awaitFirstDown
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntSize
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 签名板的数据与操作：
 * ```
 * val sign = rememberSignatureState()
 * SignaturePad(sign)
 * AppButton("提交", enabled = !sign.isEmpty) { upload(sign.toSvg()) }
 * ```
 */
@Stable
class SignatureState {
    internal val strokes = mutableStateListOf<List<Offset>>()
    internal var current by mutableStateOf<List<Offset>>(emptyList())
    internal var canvas by mutableStateOf(IntSize.Zero)

    val isEmpty: Boolean get() = strokes.isEmpty() && current.isEmpty()

    /** 撤销最后一笔 */
    fun undo() { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }

    fun clear() { strokes.clear(); current = emptyList() }

    /** 导出 SVG 文本（透明底、黑色笔迹），体积小且放大不糊，可直接作为 `image/svg+xml` 上传；没有笔迹时返回 null */
    fun toSvg(strokeWidth: Float = 6f): String? {
        if (strokes.isEmpty()) return null
        val d = strokes.joinToString("") { s ->
            buildString {
                append("M${s[0].x.toInt()} ${s[0].y.toInt()}")
                if (s.size == 1) append("l1 0")
                for (i in 1 until s.size) {
                    val mid = (s[i - 1] + s[i]) / 2f
                    append("Q${s[i - 1].x.toInt()} ${s[i - 1].y.toInt()} ${mid.x.toInt()} ${mid.y.toInt()}")
                }
                if (s.size > 1) append("L${s.last().x.toInt()} ${s.last().y.toInt()}")
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${canvas.width} ${canvas.height}\">" +
            "<path d=\"$d\" fill=\"none\" stroke=\"#000\" stroke-width=\"$strokeWidth\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/></svg>"
    }
}

@Composable
fun rememberSignatureState(): SignatureState = remember { SignatureState() }

/** 手写签名板。写字时会拦住外层列表的滚动 */
@Composable
fun SignaturePad(
    state: SignatureState,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    strokeWidth: Dp = 3.dp,
    color: Color = AppColors.textPrimary,
    placeholder: String = UiStrings.current.signHere,
) {
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg)
            .onSizeChanged { state.canvas = it }
            .pointerInput(state) {
                val minStep = 1.5f * density
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var points = listOf(down.position)
                    state.current = points
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - points.last()).getDistance() >= minStep) {
                            points = points + change.position
                            state.current = points
                        }
                        change.consume()
                    } while (change.pressed)
                    state.strokes += points
                    state.current = emptyList()
                }
            },
    ) {
        if (state.isEmpty) {
            Text(placeholder, Modifier.align(Alignment.Center), style = TextStyle(fontSize = AppFonts.body, color = AppColors.disabled))
        }
        // 已写完的笔画单独一层，书写时只重绘当前这一笔
        val done = state.strokes.toList()
        Canvas(Modifier.fillMaxSize()) { done.forEach { ink(it, color, strokeWidth.toPx()) } }
        val current = state.current
        Canvas(Modifier.fillMaxSize()) { if (current.isNotEmpty()) ink(current, color, strokeWidth.toPx()) }
    }
}

/** 相邻点取中点做二次曲线，折线感消失 */
private fun DrawScope.ink(points: List<Offset>, color: Color, width: Float) {
    if (points.size == 1) { drawCircle(color, width / 2, points[0]); return }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            val mid = (points[i - 1] + points[i]) / 2f
            quadraticBezierTo(points[i - 1].x, points[i - 1].y, mid.x, mid.y)
        }
        lineTo(points.last().x, points.last().y)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
