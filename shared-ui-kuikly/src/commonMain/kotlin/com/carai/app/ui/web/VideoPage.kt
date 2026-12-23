package com.carai.app.ui.web

import androidx.compose.runtime.Composable
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.media.AppVideo
import com.carai.app.uikit.components.media.rememberVideoState
import com.carai.app.uikit.router.Router
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 全屏播放：`Router.open(Pages.VIDEO, mapOf("url" to url, "title" to title, "cover" to cover, "start" to positionMs))` */
@Page(Pages.VIDEO)
internal class VideoPage : AppPage() {
    @Composable
    override fun Content() {
        val video = rememberVideoState(autoPlay = true, startMs = params.optInt("start"))
        Box(Modifier.fillMaxSize().background(Color.Black).padding(top = topInset.dp, bottom = bottomInset.dp)) {
            AppVideo(
                params.optString("url"), Modifier.fillMaxSize(), video,
                cover = params.optString("cover").ifEmpty { null },
                title = params.optString("title").ifEmpty { null },
                fullscreen = true, onFullscreen = { Router.back() },
            )
        }
    }
}
