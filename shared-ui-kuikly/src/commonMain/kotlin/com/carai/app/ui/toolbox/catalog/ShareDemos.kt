package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.share.ShareChannel
import com.carai.app.core.share.ShareContent
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.share.SharePoster
import com.carai.app.uikit.components.share.share
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberSnapshotState
import com.carai.app.uikit.util.snapshotTarget
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import kotlinx.coroutines.launch

internal val shareDemos = listOf(
    ComponentDemo("share", "分享面板", "overlay.share", AppIcons.SHARE, "只显示能用的渠道；带「生成海报」，海报可以保存或分享出去。",
        code = "scope.launch { overlay.share(ShareContent.Link(url, title, description, imageUrl)) }\nscope.launch { overlay.share(ShareContent.Image(path)) }") { ShareDemo() },
    ComponentDemo("share_poster", "分享海报", "SharePoster", AppIcons.IMAGE, "图片 + 标题 + 二维码；任何一块界面都能用 snapshotTarget 存成图片。",
        code = "val snapshot = rememberSnapshotState()\nSharePoster(link, Modifier.snapshotTarget(snapshot))\nsnapshot.capture(core).onSuccess { path -> overlay.share(ShareContent.Image(path)) }") { SharePosterDemo() },
)

private val link by lazy { ShareContent.Link("https://example.com/post/1", "周末自驾：沿着海边开了 300 公里", "CarAI 社区", demoImages.first()) }

@Composable
private fun ShareDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    DemoSection("分享链接") { AppButton("分享", Modifier.fillMaxWidth()) { scope.launch { overlay.share(link) } } }
    DemoSection("直接分享到某个渠道（没接 SDK 时返回失败）") {
        AppButton("分享到微信", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
            scope.launch { Kit.core.share.share(ShareChannel.WECHAT, link).onFailure { overlay.toast(it.userMessage) } }
        }
    }
}

@Composable
private fun SharePosterDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val snapshot = rememberSnapshotState()
    var path by remember { mutableStateOf("") }
    // 网络图片存不进图片里，这里不带图；overlay.share 会先下载
    DemoSection("海报") { SharePoster(link.copy(imageUrl = ""), Modifier.snapshotTarget(snapshot)) }
    DemoSection("存成图片") {
        AppButton("生成", Modifier.fillMaxWidth()) {
            scope.launch { snapshot.capture(Kit.core).onSuccess { path = it; overlay.previewImages(listOf("file://$it")) }.onFailure { overlay.toast(it.userMessage) } }
        }
        if (path.isNotEmpty()) Caption(path)
    }
}
