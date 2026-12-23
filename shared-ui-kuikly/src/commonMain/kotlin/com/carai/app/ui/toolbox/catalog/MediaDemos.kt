package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.media.FrameAnimation
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 媒体与图形；图表、二维码等图形类演示在 GraphicsDemos.kt */
internal val mediaDemos = DemoGroup("媒体与图形", listOf(
    ComponentDemo("image", "图片", "AppImage", AppIcons.IMAGE, "网络 / 本地图片，自带加载骨架、失败占位、淡入与重试；GIF 自动播放。",
        code = "AppImage(url, Modifier.size(80.dp), shape = CircleShape)\nAppImage(url, Modifier.fillMaxWidth().aspectRatio(2f), retryable = true)") { ImageDemo() },
    ComponentDemo("image_preview", "大图预览", "ImagePreview", AppIcons.FULLSCREEN, "左右滑动、双指缩放、双击放大、单击关闭。",
        code = "val overlay = LocalOverlay.current\nImageGrid(urls) { index -> overlay.previewImages(urls, index) }") { ImagePreviewDemo() },
    ComponentDemo("frame_animation", "帧动画", "FrameAnimation", AppIcons.LAYERS, "按固定帧率切换内容或图片，适合充电、扫描这类少量帧的动效。",
        code = "FrameAnimation(frameCount = 4, fps = 4) { frame -> BatteryFrame(frame) }\nFrameAnimation(frames = urls, Modifier.size(120.dp), fps = 8)") { FrameAnimationDemo() },
) + graphicsDemos)

internal val demoImages = (1..9).map { "https://picsum.photos/seed/carai$it/600/400" }

@Composable
internal fun Caption(text: String) = Text(text, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))

@Composable
private fun ImageDemo() {
    DemoSection("形状") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Labeled("直角") { AppImage(demoImages[0], Modifier.size(72.dp)) }
            Labeled("圆角") { AppImage(demoImages[1], Modifier.size(72.dp), shape = RoundedCornerShape(AppDimens.radiusBlock)) }
            Labeled("圆形") { AppImage(demoImages[2], Modifier.size(72.dp), shape = CircleShape) }
        }
    }
    DemoSection("缩放模式") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            listOf("Crop" to ContentScale.Crop, "Fit" to ContentScale.Fit, "FillBounds" to ContentScale.FillBounds).forEach { (name, scale) ->
                Labeled(name) { AppImage(demoImages[3], Modifier.size(72.dp), scale, RoundedCornerShape(AppDimens.radiusSmall)) }
            }
        }
    }
    DemoSection("加载中 / 失败 / 无地址") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            val shape = RoundedCornerShape(AppDimens.radiusSmall)
            Labeled("加载中") { AppImage("https://example.com/loading.jpg", Modifier.size(72.dp), shape = shape) }
            Labeled("失败") { AppImage("https://example.com/fail.jpg", Modifier.size(72.dp), shape = shape) }
            Labeled("无地址") { AppImage(null, Modifier.size(72.dp), shape = shape) }
        }
    }
    DemoSection("失败后点击重试") {
        AppImage("https://example.com/fail-retry.jpg", Modifier.fillMaxWidth().height(140.dp), shape = RoundedCornerShape(AppDimens.radiusBlock), retryable = true)
    }
    DemoSection("九宫格（自动决定列数，超出显示 +N）") {
        val overlay = LocalOverlay.current
        ImageGrid(demoImages) { overlay.previewImages(demoImages, it) }
    }
}

@Composable
private fun Labeled(name: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { content(); Caption(name) }
}

@Composable
private fun ImagePreviewDemo() {
    val overlay = LocalOverlay.current
    DemoSection("点击任意一张") {
        ImageGrid(demoImages.take(6)) { overlay.previewImages(demoImages.take(6), it) }
    }
    DemoSection("单张") {
        AppImage(demoImages[7], Modifier.fillMaxWidth().height(160.dp).clickable { overlay.previewImages(listOf(demoImages[7]), 0) }, shape = RoundedCornerShape(AppDimens.radiusBlock))
    }
}

@Composable
private fun FrameAnimationDemo() {
    var playing by remember { mutableStateOf(true) }
    DemoSection("充电中（自绘 5 帧）") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            FrameAnimation(frameCount = 5, Modifier.size(96.dp, 44.dp), fps = 3, playing = playing) { ChargeFrame(it) }
            AppButton(if (playing) "暂停" else "播放", Modifier.width(96.dp), secondary = true) { playing = !playing }
        }
    }
    DemoSection("只播放一次") {
        var round by remember { mutableStateOf(0) }
        var done by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            key(round) { FrameAnimation(frameCount = 5, Modifier.size(96.dp, 44.dp), fps = 4, loop = false, onFinish = { done = true }) { ChargeFrame(it) } }
            AppButton("重播", Modifier.width(96.dp), secondary = true) { done = false; round++ }
            Caption(if (done) "已播完" else "播放中")
        }
    }
    DemoSection("图片帧") {
        FrameAnimation(demoImages.take(4), Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)), fps = 2, contentScale = ContentScale.Crop)
    }
}

/** 电池外框 + 逐格点亮 */
@Composable
private fun ChargeFrame(frame: Int) {
    val line = AppColors.textSecondary
    val fill = AppColors.success
    Canvas(Modifier.fillMaxSize()) {
        val w = 2.dp.toPx()
        val body = Size(size.width - 8.dp.toPx(), size.height)
        drawRoundRect(line, Offset(w / 2, w / 2), Size(body.width - w, body.height - w), CornerRadius(10.dp.toPx(), 10.dp.toPx()), Stroke(w))
        drawRoundRect(line, Offset(body.width + 2.dp.toPx(), size.height * 0.32f), Size(4.dp.toPx(), size.height * 0.36f), CornerRadius(w, w))
        val pad = 6.dp.toPx()
        val gap = 3.dp.toPx()
        val cell = (body.width - pad * 2 - gap * 3) / 4
        repeat(frame) { i -> drawRoundRect(fill, Offset(pad + i * (cell + gap), pad), Size(cell, body.height - pad * 2), CornerRadius(5.dp.toPx(), 5.dp.toPx())) }
    }
}
