package com.carai.app.uikit.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.Dp

/**
 * 一个矢量图标：24×24 网格，路径只含绝对坐标的 M / L / C / Q / Z（由 tools/icons 归一化）。
 * @param filled 实心版本（选中态）；null 表示没有，用线性版本代替
 * @param stroke true = 描边绘制（线宽 1.5，和通用图标一样粗）；false = 路径本身就是轮廓，直接填充
 */
@Immutable
class IconData(val name: String, private val regular: String, private val filled: String? = null, val stroke: Boolean = false) {
    private val regularOps by lazy { parse(regular) }
    private val filledOps by lazy { filled?.let(::parse) }

    internal fun ops(useFilled: Boolean): List<Op> = (if (useFilled) filledOps else null) ?: regularOps

    internal class Op(val type: Char, val p: FloatArray)

    private fun parse(d: String): List<Op> {
        val out = ArrayList<Op>()
        var i = 0
        while (i < d.length) {
            val type = d[i++]
            val start = i
            while (i < d.length && d[i] !in "MLCQZ") i++
            val nums = if (i == start) FloatArray(0) else d.substring(start, i).split(' ').let { s -> FloatArray(s.size) { s[it].toFloat() } }
            out += Op(type, nums)
        }
        return out
    }
}

/**
 * 图标。所有图标按同一网格绘制，相同 [size] 看起来一样大；页面里统一用 [AppDimens] 的 iconS / iconM / iconL 三档。
 * @param filled 选中态用实心版本
 */
@Composable
fun AppIcon(icon: IconData, modifier: Modifier = Modifier, size: Dp = AppDimens.iconM, tint: Color = AppColors.textPrimary, filled: Boolean = false) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 24f
        val path = Path()
        icon.ops(filled).forEach { op ->
            val p = op.p
            when (op.type) {
                'M' -> path.moveTo(p[0] * k, p[1] * k)
                'L' -> path.lineTo(p[0] * k, p[1] * k)
                'C' -> path.cubicTo(p[0] * k, p[1] * k, p[2] * k, p[3] * k, p[4] * k, p[5] * k)
                'Q' -> path.quadraticBezierTo(p[0] * k, p[1] * k, p[2] * k, p[3] * k)
                'Z' -> path.close()
            }
        }
        if (icon.stroke) drawPath(path, tint, style = Stroke(width = 1.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        else drawPath(path, tint)
    }
}
