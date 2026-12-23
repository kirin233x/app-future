package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 设计稿坐标 → 画布坐标 */
private class Pen(private val scope: DrawScope, width: Float) {
    val k = scope.size.width / width

    fun at(x: Float, y: Float) = Offset(x * k, y * k)

    fun path(build: Builder.() -> Unit): Path = Path().also { Builder(it).build() }

    fun line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, w: Float) =
        scope.drawLine(color, at(x1, y1), at(x2, y2), w * k, StrokeCap.Round)

    inner class Builder(private val p: Path) {
        fun m(x: Float, y: Float) = p.moveTo(x * k, y * k)
        fun l(x: Float, y: Float) = p.lineTo(x * k, y * k)
        fun c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = p.cubicTo(x1 * k, y1 * k, x2 * k, y2 * k, x * k, y * k)
        fun z() = p.close()
    }
}

/**
 * 车辆侧视插画（自绘，车头朝左）。服务端没有下发车型图时使用。
 * @param lightsOn 解锁后点亮大灯和尾灯
 */
@Composable
internal fun CarSideArt(modifier: Modifier = Modifier, lightsOn: Boolean = false) {
    val dark = AppColors.isDark
    val light by animateFloatAsState(if (lightsOn) 1f else 0f, tween(AppMotion.SLOW))
    Canvas(modifier.aspectRatio(320f / 112f)) {
        val pen = Pen(this, 320f)
        val k = pen.k
        val top = if (dark) Color(0xFFD5DBE6) else Color(0xFFFFFFFF)
        val mid = if (dark) Color(0xFF8D98AC) else Color(0xFFC9D3E3)
        val low = if (dark) Color(0xFF4B5569) else Color(0xFF8E9BB3)

        // 地面阴影：几层椭圆叠出柔边
        for (i in 0 until 5) {
            val w = 292f - i * 16f
            val h = 13f - i * 2f
            drawOval(Color.Black.copy(alpha = if (dark) 0.16f else 0.05f), pen.at(160f - w / 2, 99f - h / 2), Size(w * k, h * k))
        }

        val body = pen.path {
            m(13f, 80f)
            c(10f, 70f, 14f, 62f, 28f, 58f)
            c(48f, 52f, 70f, 49f, 92f, 46f)
            c(116f, 28f, 138f, 19f, 172f, 19f)
            c(210f, 19f, 236f, 31f, 260f, 44f)
            c(280f, 45f, 298f, 48f, 304f, 54f)
            c(309f, 62f, 310f, 74f, 306f, 82f)
            c(303f, 88f, 296f, 90f, 288f, 90f)
            l(30f, 90f)
            c(20f, 90f, 15f, 87f, 13f, 80f)
            z()
        }
        drawPath(body, Brush.verticalGradient(listOf(top, mid, low), startY = 19f * k, endY = 92f * k))

        // 车窗：一整块弧形玻璃，B 柱分隔
        val glass = pen.path {
            m(104f, 46f)
            c(124f, 32f, 144f, 25f, 172f, 25f)
            c(200f, 25f, 222f, 33f, 240f, 44f)
            c(236f, 46f, 228f, 47f, 218f, 47f)
            l(112f, 49f)
            c(106f, 49f, 102f, 48f, 104f, 46f)
            z()
        }
        drawPath(glass, Brush.verticalGradient(listOf(Color(0xFF4A5870), Color(0xFF1B2230)), startY = 25f * k, endY = 49f * k))
        drawPath(pen.path { m(128f, 48.5f); l(146f, 28f); l(158f, 26f); l(141f, 48.3f); z() }, Color.White.copy(alpha = 0.10f))
        pen.line(mid, 170f, 25.5f, 168f, 48f, 2.4f)

        // 腰线、门缝、门把手、裙边
        val seam = Color(0xFF2A3346).copy(alpha = 0.28f)
        drawPath(pen.path { m(34f, 63f); c(100f, 54f, 220f, 53f, 298f, 60f) }, Color.White.copy(alpha = if (dark) 0.35f else 0.8f), style = Stroke(1.2f * k, cap = StrokeCap.Round))
        drawPath(pen.path { m(109f, 49f); c(105f, 60f, 106f, 74f, 112f, 85f) }, seam, style = Stroke(0.9f * k))
        pen.line(seam, 168f, 48f, 170f, 86f, 0.9f)
        drawPath(pen.path { m(226f, 47f); c(232f, 56f, 228f, 66f, 220f, 74f) }, seam, style = Stroke(0.9f * k))
        pen.line(Color(0xFF2A3346).copy(alpha = 0.45f), 150f, 58f, 161f, 57.6f, 1.6f)
        pen.line(Color(0xFF2A3346).copy(alpha = 0.45f), 206f, 57.6f, 217f, 58f, 1.6f)
        drawPath(pen.path { m(96f, 90f); l(224f, 90f); c(222f, 86f, 218f, 85f, 212f, 85f); l(108f, 85f); c(102f, 85f, 98f, 86f, 96f, 90f); z() }, Color(0xFF1B2230).copy(alpha = 0.75f))

        // 灯：关闭时是灯罩，点亮后变色并带光束
        val head = pen.path { m(18f, 67f); c(26f, 61f, 38f, 59f, 50f, 58f); c(44f, 63f, 34f, 66f, 19f, 70f); z() }
        drawPath(head, Color(0xFFF7FAFF))
        if (light > 0f) {
            drawPath(pen.path { m(18f, 65f); l(-6f, 58f); l(-6f, 88f); l(18f, 71f); z() }, Color(0xFF8FB4FF).copy(alpha = 0.35f * light))
            drawPath(head, Color(0xFFBFD6FF).copy(alpha = light))
        }
        drawPath(pen.path { m(306f, 58f); c(298f, 57f, 288f, 57f, 280f, 58f); c(288f, 62f, 298f, 63f, 307.5f, 63f); z() }, Color(0xFFE5484D).copy(alpha = 0.65f + 0.35f * light))

        wheel(pen, 68f, 86f)
        wheel(pen, 254f, 86f)
    }
}

private fun DrawScope.wheel(pen: Pen, x: Float, y: Float) {
    val k = pen.k
    val c = pen.at(x, y)
    drawCircle(Color(0xFF141922), 19.5f * k, c)
    drawCircle(Color(0xFF232A36), 16.5f * k, c)
    drawCircle(Color(0xFFB9C3D4), 12.5f * k, c)
    drawCircle(Color(0xFF3A4457), 11f * k, c)
    for (i in 0 until 5) {
        val a = (i * 72 - 90) * PI.toFloat() / 180f
        drawLine(Color(0xFFD9E0EC), c, Offset(c.x + cos(a) * 11.5f * k, c.y + sin(a) * 11.5f * k), 2.6f * k, StrokeCap.Round)
    }
    drawCircle(Color(0xFFEDF1F8), 3f * k, c)
}

/** 俯视车辆（胎压、门窗示意），车头朝上。[alerts] 按左前、右前、左后、右后标红异常轮胎 */
@Composable
internal fun CarTopArt(modifier: Modifier = Modifier, alerts: List<Boolean> = emptyList()) {
    val dark = AppColors.isDark
    val danger = AppColors.danger
    Canvas(modifier.aspectRatio(100f / 190f)) {
        val pen = Pen(this, 100f)
        val k = pen.k
        val edge = if (dark) Color(0xFF6B7689) else Color(0xFFB4C0D3)
        val fill = if (dark) listOf(Color(0xFF3B4352), Color(0xFF2B323F)) else listOf(Color(0xFFF7F9FC), Color(0xFFDDE4EF))
        val glass = if (dark) Color(0xFF11151C) else Color(0xFF4A5870)

        listOf(8f to 34f, 82f to 34f, 8f to 128f, 82f to 128f).forEachIndexed { i, (x, y) ->
            val bad = alerts.getOrNull(i) == true
            if (bad) drawRoundRect(danger.copy(alpha = 0.22f), pen.at(x - 4f, y - 4f), Size(18f * k, 36f * k), CornerRadius(8f * k))
            drawRoundRect(if (bad) danger else Color(0xFF232A36), pen.at(x, y), Size(10f * k, 28f * k), CornerRadius(4f * k))
        }
        val body = pen.path {
            m(50f, 4f)
            c(72f, 4f, 84f, 12f, 86f, 34f)
            c(88f, 70f, 88f, 120f, 86f, 158f)
            c(84f, 178f, 72f, 186f, 50f, 186f)
            c(28f, 186f, 16f, 178f, 14f, 158f)
            c(12f, 120f, 12f, 70f, 14f, 34f)
            c(16f, 12f, 28f, 4f, 50f, 4f)
            z()
        }
        drawPath(body, Brush.verticalGradient(fill, startY = 0f, endY = size.height))
        drawPath(body, edge, style = Stroke(1.4f * k))
        // 前后风挡与侧窗围出车顶
        drawPath(pen.path { m(22f, 62f); c(36f, 52f, 64f, 52f, 78f, 62f); l(72f, 80f); c(60f, 75f, 40f, 75f, 28f, 80f); z() }, glass)
        drawPath(pen.path { m(28f, 144f); c(40f, 148f, 60f, 148f, 72f, 144f); l(77f, 160f); c(62f, 168f, 38f, 168f, 23f, 160f); z() }, glass)
        drawPath(pen.path { m(20f, 70f); l(25f, 84f); l(25f, 140f); l(20f, 152f); z() }, glass.copy(alpha = 0.8f))
        drawPath(pen.path { m(80f, 70f); l(75f, 84f); l(75f, 140f); l(80f, 152f); z() }, glass.copy(alpha = 0.8f))
        // 引擎盖棱线
        drawPath(pen.path { m(34f, 14f); c(30f, 28f, 29f, 40f, 30f, 50f) }, edge.copy(alpha = 0.7f), style = Stroke(1f * k))
        drawPath(pen.path { m(66f, 14f); c(70f, 28f, 71f, 40f, 70f, 50f) }, edge.copy(alpha = 0.7f), style = Stroke(1f * k))
    }
}
