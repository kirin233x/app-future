package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.CoreGraph
import com.carai.app.core.audio.RecordedAudio
import com.carai.app.core.media.MediaSource
import com.carai.app.core.media.PickedVideo
import com.carai.app.core.media.VideoPickOptions
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.components.media.AppVideo
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 录音和播放：声波来自 `recorder.state` 的音量 */
@Composable
internal fun AudioSection(core: CoreGraph) {
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    val recording by core.recorder.state.collectAsState()
    val playback by core.player.state.collectAsState()
    var audio by remember { mutableStateOf<RecordedAudio?>(null) }
    var levels by remember { mutableStateOf(List(BARS) { 0f }) }

    LaunchedEffect(recording) { levels = recording?.let { (levels + it.level).takeLast(BARS) } ?: List(BARS) { 0f } }
    if (recording != null) {
        Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            levels.forEach { Box(Modifier.weight(1f).height((4 + 36 * it).dp).background(AppColors.brand, RoundedCornerShape(2.dp))) }
        }
    }
    val now = recording
    AppButton(if (now == null) "开始录音" else "录好了（${now.durationMs / 1000} 秒）", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
        if (now != null) core.recorder.stop()
        else scope.launch { core.recorder.record().onSuccess { audio = it }.onFailure { overlay.toast(it.userMessage) } }
    }
    val file = audio ?: return
    InfoRow("录音", "${file.durationMs / 1000} 秒，${Formats.fileSize(file.size)}")
    val playing = playback?.takeIf { it.source == file.path }
    val label = if (playing == null) "播放" else if (playing.paused) "继续" else "暂停（${playing.positionMs / 1000} 秒）"
    AppButton(label, Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
        when {
            playing == null -> scope.launch { core.player.play(file.path).onFailure { overlay.toast(it.userMessage) } }
            playing.paused -> core.player.resume()
            else -> core.player.pause()
        }
    }
}

@Composable
internal fun VideoSection(core: CoreGraph) {
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    var video by remember { mutableStateOf<PickedVideo?>(null) }
    fun pick(source: MediaSource) = scope.launch {
        core.media.pickVideos(VideoPickOptions(source, maxSeconds = 15)).onSuccess { video = it.first() }.onFailure { overlay.toast(it.userMessage) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton("选视频", Modifier.weight(1f), variant = ButtonVariant.Secondary) { pick(MediaSource.ALBUM) }
        AppButton("拍视频", Modifier.weight(1f), variant = ButtonVariant.Secondary) { pick(MediaSource.CAMERA) }
    }
    video?.let {
        InfoRow("视频", "${it.width}×${it.height}，${it.durationMs / 1000} 秒，${Formats.fileSize(it.size)}")
        AppVideo(localImageUrl(it.path), Modifier.fillMaxWidth().aspectRatio(16f / 9f), cover = localImageUrl(it.coverPath))
    }
}

private const val BARS = 32
