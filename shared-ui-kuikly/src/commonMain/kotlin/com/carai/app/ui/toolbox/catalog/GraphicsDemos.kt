package com.carai.app.ui.toolbox.catalog

import com.carai.app.uikit.components.ButtonVariant
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.graphics.BarChart
import com.carai.app.uikit.components.graphics.BarCode
import com.carai.app.uikit.components.graphics.ChartColors
import com.carai.app.uikit.components.graphics.ChartSeries
import com.carai.app.uikit.components.graphics.ChartSlice
import com.carai.app.uikit.components.graphics.DonutChart
import com.carai.app.uikit.components.graphics.LineChart
import com.carai.app.uikit.components.graphics.QrCode
import com.carai.app.uikit.components.graphics.RadarAxis
import com.carai.app.uikit.components.graphics.RadarChart
import com.carai.app.uikit.components.graphics.SignaturePad
import com.carai.app.uikit.components.graphics.Watermark
import com.carai.app.uikit.components.graphics.rememberSignatureState
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.components.AppTextField
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.PathEffect
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 图表、二维码、画布、签名、水印 */
internal val graphicsDemos = listOf(
    ComponentDemo("line_chart", "折线图", "LineChart", AppIcons.CHART_LINE, "随时间变化的数据。点按或横向拖动查看每个点的数值。",
        code = "LineChart(\n    labels = listOf(\"周一\", \"周二\", \"周三\"),\n    series = listOf(ChartSeries(\"能耗\", listOf(15.2, 14.1, 16.8))),\n    unit = \" kWh\",\n)") { LineChartDemo() },
    ComponentDemo("bar_chart", "柱状图", "BarChart", AppIcons.CHART_BAR, "各时段用量对比，支持并排、堆叠和负值。",
        code = "BarChart(\n    labels = listOf(\"1月\", \"2月\", \"3月\"),\n    series = listOf(ChartSeries(\"里程\", listOf(820.0, 640.0, 910.0))),\n    unit = \" km\",\n)") { BarChartDemo() },
    ComponentDemo("donut_chart", "环形图", "DonutChart", AppIcons.CHART_DONUT, "看各部分占比，右侧列出数值；点一项高亮，再点取消。",
        code = "DonutChart(\n    listOf(ChartSlice(\"行驶\", 78.0), ChartSlice(\"空调\", 14.0)),\n    unit = \" kWh\", centerLabel = \"总能耗\",\n)") { DonutChartDemo() },
    ComponentDemo("radar_chart", "雷达图", "RadarChart", AppIcons.RADAR, "3–8 个维度的综合评价，最多 3 个系列。点维度查看数值。",
        code = "RadarChart(\n    axes = listOf(RadarAxis(\"平稳\"), RadarAxis(\"节能\"), RadarAxis(\"安全\")),\n    series = listOf(ChartSeries(\"本周\", listOf(82.0, 74.0, 91.0))),\n)") { RadarChartDemo() },
    ComponentDemo("qr_code", "二维码", "QrCode", AppIcons.QR_CODE, "本地生成，支持中文、中间放图标；深色模式保持白底保证能扫。",
        code = "QrCode(\"https://example.com/invite/1\", size = 200.dp) {\n    AppIcon(AppIcons.CAR, tint = AppColors.brand)\n}") { QrCodeDemo() },
    ComponentDemo("bar_code", "条形码", "BarCode", AppIcons.BARCODE, "Code 128，用于券码、工单号。",
        code = "BarCode(\"CAR-2026-0001\")") { BarCodeDemo() },
    ComponentDemo("canvas", "画布与图形", "Canvas", AppIcons.SHAPES, "直线、矩形、圆、弧、多边形、曲线与渐变的画法。",
        code = "Canvas(Modifier.size(64.dp)) {\n    drawCircle(color)\n    drawPath(path, Brush.verticalGradient(colors))\n}") { ShapesDemo() },
    ComponentDemo("signature", "签名板", "SignaturePad", AppIcons.SIGNATURE, "手写签名，支持撤销、清除，导出 SVG。",
        code = "val sign = rememberSignatureState()\nSignaturePad(sign)\nAppButton(\"提交\", enabled = !sign.isEmpty) { upload(sign.toSvg()) }") { SignatureDemo() },
    ComponentDemo("watermark", "水印", "Watermark", AppIcons.LAYERS, "平铺在内容上层，不影响点击。",
        code = "Watermark(\"张三 8000\") { ContractContent() }") { WatermarkDemo() },
)

private val week = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val energy = ChartSeries("本周", listOf(15.2, 14.1, 16.8, 13.9, 15.6, 18.2, 17.4))
private val energyLast = ChartSeries("上周", listOf(14.4, 15.0, 14.2, 15.8, 16.1, 16.6, 15.9))

@Composable
private fun LineChartDemo() {
    DemoSection("单系列 · 百公里能耗") { LineChart(week, listOf(energy), includeZero = false, unit = " kWh") }
    DemoSection("多系列对比") { LineChart(week, listOf(energy, energyLast), includeZero = false, unit = " kWh") }
    DemoSection("面积图 · 24 小时电量") {
        val hours = (0..23).map { "${it}时" }
        LineChart(hours, listOf(ChartSeries("电量", (0..23).map { if (it < 7) 60.0 + it * 5.0 else 95.0 - (it - 7) * 3.5 })), area = true, unit = "%")
    }
    DemoSection("有缺失数据") { LineChart(week, listOf(ChartSeries("胎压", listOf(2.4, 2.4, null, 2.5, null, 2.3, 2.4))), includeZero = false, unit = " bar", height = 160.dp) }
    DemoSection("空数据") { LineChart(emptyList(), emptyList(), height = 140.dp) }
}

@Composable
private fun BarChartDemo() {
    val months = listOf("1月", "2月", "3月", "4月", "5月", "6月")
    DemoSection("单系列 · 每月里程") { BarChart(months, listOf(ChartSeries("里程", listOf(820.0, 640.0, 910.0, 1130.0, 760.0, 980.0))), unit = " km") }
    val home = ChartSeries("家充", listOf(120.0, 96.0, 140.0, 132.0, 110.0, 125.0))
    val fast = ChartSeries("快充", listOf(40.0, 52.0, 36.0, 88.0, 30.0, 61.0))
    DemoSection("并排") { BarChart(months, listOf(home, fast), unit = " kWh") }
    DemoSection("堆叠") { BarChart(months, listOf(home, fast, ChartSeries("目的地充电", listOf(12.0, 0.0, 20.0, 35.0, 8.0, 16.0))), stacked = true, unit = " kWh") }
    DemoSection("正负值 · 能量消耗与回收") { BarChart(week, listOf(ChartSeries("净能耗", listOf(3.2, -1.1, 2.4, 1.8, -0.6, 4.1, 2.2))), unit = " kWh", height = 160.dp) }
}

@Composable
private fun DonutChartDemo() {
    DemoSection("能耗构成") {
        DonutChart(listOf(ChartSlice("行驶", 78.4), ChartSlice("空调", 14.2), ChartSlice("座舱", 5.1), ChartSlice("其他", 2.3)), unit = " kWh", centerLabel = "总能耗")
    }
    DemoSection("超过 6 项自动合并为「其他」") {
        DonutChart(listOf(ChartSlice("通勤", 420.0), ChartSlice("自驾", 260.0), ChartSlice("接送", 180.0), ChartSlice("购物", 95.0), ChartSlice("运动", 60.0), ChartSlice("聚会", 40.0), ChartSlice("就医", 12.0)), unit = " km", centerLabel = "本月里程")
    }
    DemoSection("空数据") { DonutChart(emptyList()) }
}

@Composable
private fun RadarChartDemo() {
    val axes = listOf("平稳", "节能", "安全", "专注", "守规").map { RadarAxis(it) }
    DemoSection("驾驶评分") { RadarChart(axes, listOf(ChartSeries("本周", listOf(82.0, 74.0, 91.0, 68.0, 95.0)))) }
    DemoSection("两周对比") {
        RadarChart(axes, listOf(ChartSeries("本周", listOf(82.0, 74.0, 91.0, 68.0, 95.0)), ChartSeries("上周", listOf(70.0, 85.0, 78.0, 80.0, 88.0))))
    }
}

@Composable
private fun QrCodeDemo() {
    DemoSection("基础 / 带图标") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            QrCode("https://example.com/invite/1?from=工具箱", size = 148.dp)
            QrCode("https://example.com/invite/1?from=工具箱", size = 148.dp) { AppIcon(AppIcons.CAR, size = 22.dp, tint = AppColors.brand) }
        }
    }
    DemoSection("实时生成") {
        var text by remember { mutableStateOf("你好，CarAI") }
        AppTextField(text, { text = it }, "输入内容")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrCode(text.ifEmpty { " " }, size = 200.dp, color = Color(0xFF1B3FA8)) }
    }
}

@Composable
private fun BarCodeDemo() {
    DemoSection("券码") { BarCode("CAR-2026-0001") }
    DemoSection("不显示文字") { BarCode("8800123456", height = 44.dp, showText = false) }
    DemoSection("含不支持的字符") { BarCode("券码 001") }
}

@Composable
private fun ShapesDemo() {
    val a = ChartColors.series
    val items: List<Pair<String, DrawScope.() -> Unit>> = listOf(
        "直线 / 虚线" to {
            drawLine(a[0], Offset(0f, size.height * 0.3f), Offset(size.width, size.height * 0.3f), 3.dp.toPx(), StrokeCap.Round)
            drawLine(a[0], Offset(0f, size.height * 0.7f), Offset(size.width, size.height * 0.7f), 3.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(12f, 14f)))
        },
        "圆角矩形" to { drawRoundRect(a[1], Offset(0f, size.height * 0.15f), Size(size.width, size.height * 0.7f), CornerRadius(10.dp.toPx(), 10.dp.toPx())) },
        "圆 / 圆环" to {
            drawCircle(a[2], size.minDimension * 0.2f)
            drawCircle(a[2], size.minDimension * 0.42f, style = Stroke(4.dp.toPx()))
        },
        "圆弧" to {
            val w = 6.dp.toPx()
            drawArc(a[3], 135f, 270f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        },
        "六边形" to {
            val r = size.minDimension / 2
            drawPath(Path().apply {
                repeat(6) { i ->
                    val t = PI / 3 * i - PI / 2
                    val x = size.width / 2 + r * cos(t).toFloat()
                    val y = size.height / 2 + r * sin(t).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }, a[4])
        },
        "贝塞尔曲线" to {
            drawPath(Path().apply {
                moveTo(3.dp.toPx(), size.height * 0.7f)
                cubicTo(size.width * 0.3f, -size.height * 0.2f, size.width * 0.6f, size.height * 1.3f, size.width - 3.dp.toPx(), size.height * 0.25f)
            }, a[5], style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        },
        "线性渐变" to { drawRoundRect(Brush.linearGradient(listOf(a[0], a[2])), Offset.Zero, size, CornerRadius(12.dp.toPx(), 12.dp.toPx())) },
        "组合：路标" to {
            val r = size.width * 0.34f
            drawPath(Path().apply {
                moveTo(size.width / 2, size.height)
                quadraticBezierTo(size.width * 0.12f, size.height * 0.62f, size.width / 2 - r, r)
                lineTo(size.width / 2 + r, r)
                quadraticBezierTo(size.width * 0.88f, size.height * 0.62f, size.width / 2, size.height)
                close()
            }, a[0])
            drawCircle(a[0], r, Offset(size.width / 2, r))
            drawCircle(Color.White, r * 0.42f, Offset(size.width / 2, r))
        },
    )
    DemoSection("常用图形") {
        items.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (name, draw) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                        Canvas(Modifier.size(52.dp)) { draw() }
                        Caption(name)
                    }
                }
            }
        }
    }
}

@Composable
private fun SignatureDemo() {
    val sign = rememberSignatureState()
    val overlay = LocalOverlay.current
    DemoSection("手写签名") {
        SignaturePad(sign)
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("撤销", Modifier.weight(1f), enabled = !sign.isEmpty, variant = ButtonVariant.Secondary) { sign.undo() }
            AppButton("清除", Modifier.weight(1f), enabled = !sign.isEmpty, variant = ButtonVariant.Secondary) { sign.clear() }
            AppButton("提交", Modifier.weight(1f), enabled = !sign.isEmpty) { overlay.toast("SVG ${sign.toSvg()?.length} 字符") }
        }
    }
}

@Composable
private fun WatermarkDemo() {
    DemoSection("合同") {
        Watermark("CarAI 8000") {
            Column(Modifier.fillMaxWidth().padding(vertical = AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Text("车辆试驾协议", style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary))
                Text("1. 试驾人须持有效驾驶证，并在工作人员陪同下按指定路线试驾。\n2. 试驾期间请遵守交通法规，全程系好安全带。\n3. 因试驾人违规造成的损失由试驾人承担。\n4. 本协议一式两份，签字后生效。", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textBody, lineHeight = 26.sp))
            }
        }
    }
}
