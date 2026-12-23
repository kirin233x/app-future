package com.carai.app.uikit.components.graphics

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.qrcode.Code128
import com.carai.app.core.qrcode.QrEcc
import com.carai.app.core.qrcode.QrEncoder
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Rect
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.max

// 深色模式下也保持白底黑码：反色二维码很多扫码器不识别
private val CODE_DARK = Color(0xFF111318)

/**
 * 二维码。内容可含中文，过长（超过约 2.9KB）时显示提示。
 * ```
 * QrCode("https://example.com/invite/1")
 * QrCode(url, size = 200.dp) { AppIcon(AppIcons.CAR, tint = AppColors.brand) }   // 中间放 logo
 * ```
 * @param ecc 纠错级别；默认无 logo 用 M，有 logo 用 H
 * @param color 码的颜色，与白底要有足够对比
 * @param quietZone 四周留白的模块数，标准是 4；已经放在白卡片里可以调小
 * @param logo 中间的图标，占边长的 22%，自动加白底
 */
@Composable
fun QrCode(
    content: String,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    ecc: QrEcc? = null,
    color: Color = CODE_DARK,
    quietZone: Int = 2,
    logo: (@Composable () -> Unit)? = null,
) {
    val level = ecc ?: if (logo != null) QrEcc.H else QrEcc.M
    val matrix = remember(content, level) { QrEncoder.encode(content, level) }
    Box(modifier.size(size).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(Color.White), contentAlignment = Alignment.Center) {
        if (matrix == null) {
            Text(UiStrings.current.qrTooLong, style = TextStyle(fontSize = AppFonts.tiny, color = CODE_DARK))
            return@Box
        }
        val runs = remember(matrix) { matrix.runs() }
        Canvas(Modifier.fillMaxSize()) {
            // 模块取整到像素，边缘才锐利；余数平分到四周
            val cell = max(1f, floor(this.size.width / (matrix.size + quietZone * 2)))
            val origin = floor((this.size.width - cell * matrix.size) / 2)
            val path = Path()
            runs.forEach { r ->
                val x = origin + r.x * cell
                val y = origin + r.y * cell
                path.addRect(Rect(x, y, x + r.length * cell, y + cell))
            }
            drawPath(path, color)
        }
        if (logo != null) {
            Box(
                Modifier.size(size * 0.22f).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(Color.White).padding(3.dp),
                contentAlignment = Alignment.Center,
            ) { logo() }
        }
    }
}

/**
 * 条形码（Code 128，支持可见 ASCII 字符），用于券码、工单号。
 * ```
 * BarCode("CAR-2026-0001")
 * ```
 * @param showText 在条码下方显示内容，扫不出来时可人工输入
 */
@Composable
fun BarCode(content: String, modifier: Modifier = Modifier, height: Dp = 64.dp, showText: Boolean = true) {
    val widths = remember(content) { Code128.encode(content) }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusSmall)).background(Color.White).padding(vertical = AppDimens.space3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.space2),
    ) {
        if (widths == null) {
            Text(UiStrings.current.barcodeUnsupported, style = TextStyle(fontSize = AppFonts.tiny, color = CODE_DARK))
            return@Column
        }
        Canvas(Modifier.fillMaxWidth().height(height)) {
            // 两侧各留 10 个单位的静区
            val unit = max(1f, floor(size.width / (widths.sum() + 20)))
            var x = floor((size.width - unit * widths.sum()) / 2)
            val path = Path()
            widths.forEachIndexed { i, w ->
                if (i % 2 == 0) path.addRect(Rect(x, 0f, x + w * unit, size.height))
                x += w * unit
            }
            drawPath(path, CODE_DARK)
        }
        if (showText) Text(content, style = TextStyle(fontSize = AppFonts.caption, color = CODE_DARK, letterSpacing = 2.sp))
    }
}
