package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.components.MIN_ALPHA
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.ContentScale
import kotlinx.coroutines.delay

/**
 * 逐帧动画（帧由调用方绘制）：图标、充电、扫描等少量帧的动效。
 * ```
 * FrameAnimation(frameCount = 4, fps = 6) { frame -> BatteryFrame(frame) }
 * ```
 * App 在后台、所在 Tab 没选中时自动停在当前帧。
 * @param playing false 时停在当前帧
 * @param loop false 时播完停在最后一帧并回调 [onFinish]
 */
@Composable
fun FrameAnimation(
    frameCount: Int,
    modifier: Modifier = Modifier,
    fps: Int = 12,
    playing: Boolean = true,
    loop: Boolean = true,
    onFinish: () -> Unit = {},
    content: @Composable BoxScope.(frame: Int) -> Unit,
) {
    if (frameCount <= 0) return
    var frame by remember(frameCount) { mutableStateOf(0) }
    val finish by rememberUpdatedState(onFinish)
    val foreground by Kit.core.lifecycle.foreground.collectAsState()
    val active = playing && foreground && LocalTabActive.current.value
    LaunchedEffect(frameCount, fps, active, loop) {
        if (!active) return@LaunchedEffect
        if (!loop && frame == frameCount - 1) frame = 0
        while (loop || frame < frameCount - 1) {
            delay(1000L / fps.coerceIn(1, 60))
            frame = (frame + 1) % frameCount
        }
        finish()
    }
    Box(modifier) { content(frame) }
}

/**
 * 逐帧动画（帧是图片，按顺序播放）。所有帧叠放、只切换透明度，避免换图时闪白，因此只适合几十帧以内的小图；
 * 更长的用 GIF / 动态 WebP 直接交给 [AppImage]。
 * ```
 * FrameAnimation(frames = listOf(url1, url2, url3), Modifier.size(120.dp), fps = 8)
 * ```
 */
@Composable
fun FrameAnimation(
    frames: List<String>,
    modifier: Modifier = Modifier,
    fps: Int = 12,
    playing: Boolean = true,
    loop: Boolean = true,
    contentScale: ContentScale = ContentScale.Fit,
    onFinish: () -> Unit = {},
) {
    FrameAnimation(frames.size, modifier, fps, playing, loop, onFinish) { current ->
        frames.forEachIndexed { i, url ->
            AppImage(url, Modifier.fillMaxSize().graphicsLayer { alpha = if (i == current) 1f else MIN_ALPHA }, contentScale, placeholder = Color.Transparent, fadeIn = false)
        }
    }
}
