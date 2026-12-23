package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppImage
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.layout.boundsInRoot
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.core.views.PlayState
import com.tencent.kuikly.core.views.VideoPlayControl
import com.tencent.kuikly.core.views.VideoView
import com.tencent.kuikly.lifecycle.Lifecycle
import com.tencent.kuikly.lifecycle.LifecycleEventObserver
import com.tencent.kuikly.lifecycle.compose.LocalLifecycleOwner

/**
 * 视频播放器：封面、播放控制条（进度拖动、时间、静音、全屏）、缓冲与失败重试；滑出屏幕或页面切到后台自动暂停，回来继续。
 * 需要宿主注册播放器适配（三端已接入，见 docs/modules/native-view.md）。
 * ```
 * AppVideo(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), cover = coverUrl, onFullscreen = { Router.push(Pages.VIDEO, ...) })
 * AppVideo(url, modifier, rememberVideoState(autoPlay = true, muted = true), controls = false, loop = true)   // 背景短片
 * ```
 * @param url http(s) 或 `file://`；同一个地址只加载一次，换地址会重建播放器
 * @param title 控制条上方的标题，一般只在全屏时传
 * @param onFullscreen 点全屏按钮；null = 不显示按钮。组件不自己弹全屏，由页面决定怎么展示
 * @param fullscreen 当前就是全屏展示，按钮变成「退出全屏」
 */
@Composable
fun AppVideo(
    url: String,
    modifier: Modifier = Modifier,
    state: VideoState = rememberVideoState(),
    cover: String? = null,
    title: String? = null,
    fit: VideoFit = VideoFit.CONTAIN,
    controls: Boolean = true,
    loop: Boolean = false,
    fullscreen: Boolean = false,
    onFullscreen: (() -> Unit)? = null,
) {
    var onScreen by remember { mutableStateOf(true) }
    var pageVisible by remember { mutableStateOf(true) }
    var firstFrame by remember(url, state.attempt) { mutableStateOf(false) }
    val repeat by rememberUpdatedState(loop)
    PageVisibility { pageVisible = it }
    Box(modifier.background(Color.Black).clipToBounds().onGloballyPositioned { onScreen = !it.boundsInRoot().isEmpty }) {
        if (state.created) {
            key(url, state.attempt) {
                val playing = state.wantPlay && onScreen && pageVisible
                MakeKuiklyComposeNode<VideoView>(
                    { VideoView() },
                    Modifier.fillMaxSize(),
                    viewInit = {
                        getViewEvent().run {
                            playStateDidChanged { s, _ -> state.onNative(s, repeat) }
                            playTimeDidChanged { cur, total ->
                                if (total > 0) state.durationMs = total
                                // 播完后有的平台还会补一次时间回调，不能把进度又改回去
                                // 首帧前各端会先报一次 0，不能覆盖起播 / 续播位置
                                if (state.status != VideoStatus.ENDED && (firstFrame || state.positionMs == 0)) state.positionMs = cur
                            }
                            firstFrameDidDisplay { if (!firstFrame) { firstFrame = true; state.onFirstFrame() } }
                        }
                    },
                    viewUpdate = { v ->
                        v.getViewAttr().run {
                            when (fit) {
                                VideoFit.CONTAIN -> resizeModeToContain()
                                VideoFit.COVER -> resizeModeToCover()
                                VideoFit.STRETCH -> resizeModeToStretch()
                            }
                            muted(state.muted)
                            src(url)
                            playControl(if (playing) VideoPlayControl.PLAY else VideoPlayControl.PAUSE)
                            if (state.seek.isNotEmpty()) "seekTo" with state.seek
                        }
                    },
                )
            }
        }
        if (cover != null && !firstFrame) AppImage(cover, Modifier.fillMaxSize(), if (fit == VideoFit.CONTAIN) ContentScale.Fit else ContentScale.Crop, placeholder = Color.Transparent)
        if (controls) VideoControls(state, title, fullscreen, onFullscreen)
    }
}

private fun VideoState.onNative(s: PlayState, loop: Boolean) {
    when (s) {
        PlayState.PLAYING -> status = VideoStatus.PLAYING
        PlayState.BUFFERING -> status = VideoStatus.LOADING
        PlayState.PAUSED -> if (status != VideoStatus.ENDED) status = VideoStatus.PAUSED
        PlayState.PLAY_END -> if (loop) seekTo(0) else {
            status = VideoStatus.ENDED
            positionMs = durationMs
            wantPlay = false
        }
        PlayState.ERROR -> { status = VideoStatus.FAILED; wantPlay = false }
        PlayState.NONE -> Unit
    }
}

/** 页面切到后台 / 被新页面盖住时回调 false */
@Composable
private fun PageVisibility(onChange: (Boolean) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val callback by rememberUpdatedState(onChange)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) callback(true)
            if (event == Lifecycle.Event.ON_PAUSE) callback(false)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
