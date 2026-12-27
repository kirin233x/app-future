package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.gestures.awaitEachGesture
import com.tencent.kuikly.compose.foundation.gestures.awaitFirstDown
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val AUTO_HIDE_MS = 3000L
private val Scrim = Color(0x99000000)

/** 播放器控制层：点画面显示 / 隐藏，播放中 3 秒无操作自动隐藏。文字和图标固定白色，因为永远叠在视频上 */
@Composable
internal fun VideoControls(state: VideoState, title: String?, fullscreen: Boolean, onFullscreen: (() -> Unit)?) {
    var visible by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    // 每次操作 +1，重新计时
    var touch by remember { mutableStateOf(0) }
    LaunchedEffect(state.status, visible, touch, dragging == null) {
        if (visible && state.status == VideoStatus.PLAYING && dragging == null) { delay(AUTO_HIDE_MS); visible = false }
    }
    LaunchedEffect(state.status) { if (state.status == VideoStatus.ENDED || state.status == VideoStatus.FAILED) visible = true }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(AppMotion.NORMAL))
    val started = state.status != VideoStatus.IDLE

    Box(Modifier.fillMaxSize().pointerInput(state) {
        detectTapGestures(
            onDoubleTap = { state.toggle(); touch++ },
            onTap = { if (state.status == VideoStatus.IDLE) state.play() else visible = !visible },
        )
    }) {
        if (alpha > 0f && started && state.status != VideoStatus.FAILED) {
            Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
                if (title != null) {
                    Box(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Scrim, Color.Transparent))).padding(AppDimens.space4)) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.subtitle, color = Color.White))
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Scrim))).padding(horizontal = AppDimens.space1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ControlButton(if (state.wantPlay && !state.interrupted) AppIcons.PAUSE else AppIcons.PLAY, if (state.wantPlay && !state.interrupted) i18n("ui_pause") else i18n("ui_play"), filled = true) { state.toggle(); touch++ }
                    val shown = dragging?.let { (it * state.durationMs).toInt() } ?: state.positionMs
                    TimeText(videoTime(shown))
                    VideoSeekBar(
                        progress = dragging ?: if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f,
                        enabled = state.durationMs > 0,
                        modifier = Modifier.weight(1f),
                        onDrag = { dragging = it },
                        onSeek = { state.seekTo((it * state.durationMs).toInt()); dragging = null; touch++ },
                    )
                    TimeText(videoTime(state.durationMs))
                    ControlButton(if (state.muted) AppIcons.MUTE else AppIcons.VOLUME, if (state.muted) i18n("ui_unmute") else i18n("ui_mute")) { state.muted = !state.muted; touch++ }
                    if (onFullscreen != null) ControlButton(if (fullscreen) AppIcons.FULLSCREEN_EXIT else AppIcons.FULLSCREEN, if (fullscreen) i18n("ui_exit_fullscreen") else i18n("ui_fullscreen")) { onFullscreen() }
                }
            }
        }
        Box(Modifier.align(Alignment.Center)) {
            when (state.status) {
                VideoStatus.LOADING -> CircularProgressIndicator(Modifier.size(36.dp), color = Color.White, strokeWidth = 3.dp)
                VideoStatus.FAILED -> Column(
                    Modifier.throttleClick { state.retry() }.padding(AppDimens.space3),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2),
                ) {
                    AppIcon(AppIcons.REFRESH, size = 28.dp, tint = Color.White)
                    Text(i18n("ui_load_failed_tap_to_retry"), style = TextStyle(fontSize = AppFonts.caption, color = Color.White))
                }
                VideoStatus.PLAYING -> Unit
                else -> Box(
                    Modifier.size(56.dp).clip(CircleShape).background(Scrim).a11y(i18n("ui_play")).throttleClick { state.play(); touch++ },
                    contentAlignment = Alignment.Center,
                ) { AppIcon(if (state.status == VideoStatus.ENDED) AppIcons.REFRESH else AppIcons.PLAY, size = 26.dp, tint = Color.White, filled = true) }
            }
        }
    }
}

@Composable
private fun ControlButton(icon: IconData, label: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(AppDimens.touchTarget).a11y(label).clickable(role = Role.Button) { onClick() }, contentAlignment = Alignment.Center) {
        AppIcon(icon, size = AppDimens.iconM, tint = Color.White, filled = filled)
    }
}

/** 定宽，数字变化时进度条不抖 */
@Composable
private fun TimeText(text: String) {
    Text(text, Modifier.width(if (text.length > 5) 50.dp else 36.dp), style = TextStyle(fontSize = AppFonts.tiny, color = Color.White, textAlign = TextAlign.Center))
}

/** 触摸区 44dp 高，拖动时圆点放大；松手才真正跳转，避免拖动中反复请求 */
@Composable
private fun VideoSeekBar(progress: Float, enabled: Boolean, modifier: Modifier, onDrag: (Float) -> Unit, onSeek: (Float) -> Unit) {
    var active by remember { mutableStateOf(false) }
    val drag by rememberUpdatedState(onDrag)
    val seek by rememberUpdatedState(onSeek)
    val brand = AppColors.brand
    Canvas(modifier.height(AppDimens.touchTarget).pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val pad = 8.dp.toPx()
        awaitEachGesture {
            fun fraction(x: Float) = ((x - pad) / (size.width - pad * 2)).coerceIn(0f, 1f)
            val down = awaitFirstDown()
            down.consume()
            active = true
            var value = fraction(down.position.x)
            drag(value)
            do {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                value = fraction(change.position.x)
                drag(value)
                change.consume()
            } while (change.pressed)
            active = false
            seek(value)
        }
    }) {
        val pad = 8.dp.toPx()
        val y = size.height / 2
        val end = size.width - pad
        val x = pad + (end - pad) * progress.coerceIn(0f, 1f)
        drawLine(Color(0x66FFFFFF), Offset(pad, y), Offset(end, y), 3.dp.toPx(), StrokeCap.Round)
        if (x > pad) drawLine(brand, Offset(pad, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(Color.White, (if (active) 8.dp else 6.dp).toPx(), Offset(x, y))
    }
}
