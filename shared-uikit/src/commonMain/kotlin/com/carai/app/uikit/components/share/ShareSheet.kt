package com.carai.app.uikit.components.share

import androidx.compose.runtime.Composable
import com.carai.app.core.CoreGraph
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.share.ShareChannel
import com.carai.app.core.share.ShareContent
import com.carai.app.core.storage.CacheDirs
import com.carai.app.core.storage.Paths
import com.carai.app.core.util.Ids
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberSnapshotState
import com.carai.app.uikit.util.snapshotTarget
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 弹出分享面板，选好渠道后直接分享并提示结果。只显示能用的渠道：没接 SDK 或没装对应 App 的不出现。
 * ```
 * scope.launch { overlay.share(ShareContent.Link(url, title, description, imageUrl)) }
 * ```
 * @param poster 分享链接时是否提供「生成海报」
 */
suspend fun OverlayController.share(content: ShareContent, poster: Boolean = true) {
    val core = Kit.core
    val channels = core.share.channels(content)
    val withPoster = poster && content is ShareContent.Link
    val picked = requests.await<String?>(null) { r, visible, onHidden -> ShareSheet(visible, channels, withPoster, r::answer, onHidden) } ?: return
    if (picked == POSTER) sharePoster(core, content as ShareContent.Link)
    else ShareChannel.of(picked)?.let { shareTo(core, it, content) }
}

private suspend fun OverlayController.sharePoster(core: CoreGraph, link: ShareContent.Link) {
    // 先把图片下载到本地，海报才能存成文件；下载不了就不带图
    val image = if (link.imageUrl.startsWith("http")) withLoading { core.downloadImage(link.imageUrl) } else link.imageUrl
    val channels = core.share.channels(ShareContent.Image(""))
    val picked = requests.await<Pair<ShareChannel, String>?>(null) { r, visible, onHidden ->
        PosterSheet(visible, link.copy(imageUrl = image), channels, r::answer, onHidden)
    } ?: return
    shareTo(core, picked.first, ShareContent.Image(picked.second, link.title))
}

private suspend fun CoreGraph.downloadImage(url: String): String {
    val target = Paths.join(files.cacheDir, CacheDirs.SHARE, "${Ids.short()}.jpg")
    return httpClient(HttpConfig()).download(url, target).getOrNull()?.let(::localImageUrl).orEmpty()
}

private suspend fun OverlayController.shareTo(core: CoreGraph, channel: ShareChannel, content: ShareContent) {
    when (val r = core.share.share(channel, content)) {
        is AppResult.Failure -> if (r.error !is AppError.Cancelled) toast(r.error.userMessage)
        is AppResult.Success -> when (channel) {
            ShareChannel.COPY_LINK -> toast(i18n("ui_copied"))
            ShareChannel.SAVE_IMAGE -> toastSuccess(i18n("ui_saved_to_album"))
            else -> Unit // 微信等不告诉用户有没有真的发出去，不提示「分享成功」
        }
    }
}

/** 渠道面板。[onPick] 收到渠道 id，或「生成海报」的 [POSTER] */
@Composable
private fun ShareSheet(visible: Boolean, channels: List<ShareChannel>, poster: Boolean, onPick: (String?) -> Unit, onHidden: () -> Unit) {
    AppBottomSheet(visible, { onPick(null) }, title = i18n("ui_share_to"), onHidden = onHidden) {
        val items = channels.map { it.entry() }.toMutableList()
        // 「更多」始终在最后
        if (poster) items.add(items.lastIndex.coerceAtLeast(0), EntryItem(POSTER, i18n("ui_share_poster"), AppIcons.IMAGE))
        EntryGrid(items, Modifier.padding(horizontal = AppDimens.space4, vertical = AppDimens.space3)) { onPick(it.key) }
    }
}

@Composable
private fun PosterSheet(
    visible: Boolean, link: ShareContent.Link, channels: List<ShareChannel>,
    onPick: (Pair<ShareChannel, String>?) -> Unit, onHidden: () -> Unit,
) {
    val snapshot = rememberSnapshotState()
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    AppBottomSheet(visible, { onPick(null) }, title = i18n("ui_share_poster"), onHidden = onHidden) {
        // 屏幕矮（横屏、合上的折叠屏）时可以滚动
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(AppDimens.space4),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space4), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item { SharePoster(link, Modifier.widthIn(max = 320.dp).snapshotTarget(snapshot)) }
            item {
                EntryGrid(channels.map { it.entry() }) { item ->
                    val channel = ShareChannel.of(item.key) ?: return@EntryGrid
                    scope.launch {
                        when (val r = overlay.withLoading { snapshot.capture(Kit.core) }) {
                            is AppResult.Success -> onPick(channel to r.value)
                            is AppResult.Failure -> overlay.toastError(r.error.userMessage)
                        }
                    }
                }
            }
        }
    }
}

private fun ShareChannel.entry(): EntryItem = when (this) {
    ShareChannel.WECHAT -> EntryItem(id, i18n("ui_share_wechat"), AppIcons.WECHAT, tint = Color(0xFF07C160))
    ShareChannel.WECHAT_TIMELINE -> EntryItem(id, i18n("ui_share_wechat_timeline"), AppIcons.MOMENTS, tint = Color(0xFF07C160))
    ShareChannel.WEIBO -> EntryItem(id, i18n("ui_share_weibo"), AppIcons.WEIBO, tint = Color(0xFFE6162D))
    ShareChannel.DOUYIN -> EntryItem(id, i18n("ui_share_douyin"), AppIcons.DOUYIN)
    ShareChannel.XIAOHONGSHU -> EntryItem(id, i18n("ui_share_xiaohongshu"), AppIcons.NOTEBOOK, tint = Color(0xFFFF2442))
    ShareChannel.IM -> EntryItem(id, i18n("ui_share_im"), AppIcons.MESSAGE)
    ShareChannel.COPY_LINK -> EntryItem(id, i18n("ui_share_copy_link"), AppIcons.LINK)
    ShareChannel.SAVE_IMAGE -> EntryItem(id, i18n("ui_share_save_image"), AppIcons.DOWNLOAD)
    ShareChannel.SYSTEM -> EntryItem(id, i18n("ui_share_system"), AppIcons.MORE)
}

private const val POSTER = "poster"
