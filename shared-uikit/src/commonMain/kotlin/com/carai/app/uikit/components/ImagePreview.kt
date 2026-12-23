package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animate
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.awaitEachGesture
import com.tencent.kuikly.compose.foundation.gestures.awaitFirstDown
import com.tencent.kuikly.compose.foundation.gestures.calculateCentroid
import com.tencent.kuikly.compose.foundation.gestures.calculatePan
import com.tencent.kuikly.compose.foundation.gestures.calculateZoom
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.input.pointer.positionChanged
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * 全屏大图预览的内容：左右滑动、双指缩放、双击放大、单击关闭、长按回调。
 * 只画铺满的黑底内容；进出场动画与返回键由 OverlayHost 负责，一般用 `LocalOverlay.current.previewImages(urls, index)` 调起。
 */
@Composable
fun ImagePreview(urls: List<String>, initialIndex: Int, onDismiss: () -> Unit) = ImagePreview(urls, initialIndex, null, onDismiss)

/** @param onLongPress 长按某张图，通常弹出「保存 / 分享」菜单；null = 不响应 */
@Composable
fun ImagePreview(urls: List<String>, initialIndex: Int, onLongPress: ((index: Int) -> Unit)?, onDismiss: () -> Unit) {
    val state = rememberPagerState(initialPage = initialIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) { urls.size }
    // 放大后手指用来拖动图片，不能再翻页
    var zooming by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state, Modifier.fillMaxSize(), userScrollEnabled = !zooming, pageSpacing = AppDimens.space4) { page ->
            ZoomableImage(
                urls[page],
                active = page == state.currentPage,
                onZooming = { if (page == state.currentPage) zooming = it },
                onTap = onDismiss,
                onLongPress = onLongPress?.let { f -> { f(page) } },
            )
        }
        if (urls.size > 1) {
            Text(
                "${state.currentPage + 1} / ${urls.size}",
                Modifier.align(Alignment.BottomCenter).padding(bottom = AppDimens.space6 * 2).clip(CircleShape)
                    .background(Color(0x66000000)).padding(horizontal = AppDimens.space3, vertical = AppDimens.space1),
                style = TextStyle(fontSize = AppFonts.caption, color = Color.White),
            )
        }
    }
}

/** 预览状态（OverlayController 内部使用） */
internal class PreviewSpec(val urls: List<String>, val index: Int)

/** 图片缩放与平移。坐标以视口中心为原点，单位像素 */
@Stable
private class ZoomState {
    var scale by mutableStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var viewport = IntSize.Zero
    var image = Size.Zero

    /** 图片边缘不会被拖进视口里 */
    fun clamp(o: Offset, s: Float): Offset {
        if (viewport.width == 0 || image.width <= 0f || image.height <= 0f) return Offset.Zero
        val fit = min(viewport.width / image.width, viewport.height / image.height)
        val maxX = max(0f, (image.width * fit * s - viewport.width) / 2)
        val maxY = max(0f, (image.height * fit * s - viewport.height) / 2)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    /** 以 [center]（视口坐标）为不动点缩放到 [target] 时的偏移 */
    fun offsetFor(center: Offset, target: Float, pan: Offset = Offset.Zero): Offset {
        val c = center - Offset(viewport.width / 2f, viewport.height / 2f)
        return clamp((offset - c) * (target / scale) + c + pan, target)
    }

    suspend fun animateTo(targetScale: Float, targetOffset: Offset) {
        val s0 = scale
        val o0 = offset
        animate(0f, 1f, animationSpec = tween(AppMotion.NORMAL, easing = AppMotion.standard)) { t, _ ->
            scale = s0 + (targetScale - s0) * t
            offset = o0 + (targetOffset - o0) * t
        }
    }
}

private const val MAX_SCALE = 4f
private const val DOUBLE_TAP_SCALE = 2.5f

@Composable
private fun ZoomableImage(url: String, active: Boolean, onZooming: (Boolean) -> Unit, onTap: () -> Unit, onLongPress: (() -> Unit)?) {
    val zoom = remember(url) { ZoomState() }
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val zooming by rememberUpdatedState(onZooming)
    LaunchedEffect(active) {
        if (!active) { zoom.scale = 1f; zoom.offset = Offset.Zero }
    }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { zoom.viewport = it }
            .pointerInput(zoom) {
                detectTapGestures(
                    onDoubleTap = { p ->
                        val target = if (zoom.scale > 1.05f) 1f else DOUBLE_TAP_SCALE
                        val offset = if (target == 1f) Offset.Zero else zoom.offsetFor(p, target)
                        zooming(target > 1f)
                        scope.launch { zoom.animateTo(target, offset) }
                    },
                    onLongPress = { longPress?.invoke() },
                    onTap = { tap() },
                )
            }
            .pointerInput(zoom) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pinched = false
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 && !pinched) { pinched = true; zooming(true) }
                        if (pinched || zoom.scale > 1f) {
                            // 捏合时允许略小于原图，松手弹回，手感更自然
                            val next = (zoom.scale * event.calculateZoom()).coerceIn(0.7f, MAX_SCALE)
                            zoom.offset = zoom.offsetFor(event.calculateCentroid(useCurrent = false).takeIf { it != Offset.Unspecified } ?: Offset.Zero, next, event.calculatePan())
                            zoom.scale = next
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (pinched && zoom.scale <= 1.02f) {
                        zooming(false)
                        scope.launch { zoom.animateTo(1f, Offset.Zero) }
                    }
                }
            },
    ) {
        AppImage(
            url,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
            contentScale = ContentScale.Fit,
            placeholder = Color.Transparent,
            onLoaded = { w, h -> zoom.image = Size(w.toFloat(), h.toFloat()) },
        )
    }
}
