package com.carai.app.ui.common

import com.carai.app.core.i18n.i18n
import com.carai.app.core.media.MediaLimits
import com.carai.app.core.media.MediaSource
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.PickedMedia
import com.carai.app.core.media.PickedVideo
import com.carai.app.core.media.VideoPickOptions
import com.carai.app.core.result.AppResult
import com.carai.app.domain.AppGraph
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 所有上传页面都用它选照片和视频，数量、时长、大小的限制都写在 [limits] 里。取消返回空，失败已提示。
 * Android、iOS 打开自己的选择页（`Pages.MEDIA_PICKER`）；鸿蒙普通应用不能直接读相册，用系统选择器。
 */
internal suspend fun pickMedia(graph: AppGraph, overlay: OverlayController, limits: MediaLimits): List<PickedMedia> =
    if (graph.core.mediaLibrary.available) Router.pushForResult<List<PickedMedia>>(Pages.MEDIA_PICKER, limits.toParams()).orEmpty()
    else pickWithSystem(graph, overlay, limits, album = true)

/** 只选照片，返回本地路径 */
internal suspend fun pickPhotos(graph: AppGraph, overlay: OverlayController, maxCount: Int): List<String> =
    pickMedia(graph, overlay, MediaLimits(maxImages = maxCount)).map { it.path }

/** 只拍一张照片或一段视频；两种都行时先问 */
internal suspend fun captureMedia(graph: AppGraph, overlay: OverlayController, limits: MediaLimits): List<PickedMedia> = pickWithSystem(graph, overlay, limits, album = false)

private suspend fun pickWithSystem(graph: AppGraph, overlay: OverlayController, limits: MediaLimits, album: Boolean): List<PickedMedia> {
    val media = graph.core.media
    val images = minOf(limits.maxImages, limits.maxTotal)
    val videos = minOf(limits.maxVideos, limits.maxTotal)
    fun video(source: MediaSource) = VideoPickOptions(source, maxCount = if (source == MediaSource.ALBUM) videos else 1, maxSeconds = limits.maxVideoSeconds.takeIf { it > 0 } ?: 60, maxBytes = limits.maxVideoBytes)
    val choices = buildList<Pair<SheetAction, suspend () -> AppResult<List<PickedMedia>>>> {
        if (album && images > 0) add(SheetAction(if (videos > 0) i18n("common_choose_photos") else i18n("common_choose_from_album"), icon = AppIcons.IMAGE) to { media.pickImages(PickOptions(maxCount = images)) })
        if (album && videos > 0) add(SheetAction(i18n("common_choose_videos"), icon = AppIcons.VIDEO) to { media.pickVideos(video(MediaSource.ALBUM)) })
        if (images > 0) add(SheetAction(i18n("common_take_photo"), icon = AppIcons.CAMERA) to { media.takePhoto() })
        if (videos > 0) add(SheetAction(i18n("common_take_video"), icon = AppIcons.VIDEO) to { media.pickVideos(video(MediaSource.CAMERA)) })
    }
    val index = if (choices.size == 1) 0 else overlay.actionSheet(choices.map { it.first }) ?: return emptyList()
    return when (val result = choices[index].second()) {
        is AppResult.Success -> result.value.filter { picked ->
            // 系统选择器不管视频时长
            val tooLong = limits.maxVideoSeconds > 0 && picked is PickedVideo && picked.durationMs / 1000 > limits.maxVideoSeconds
            if (tooLong) overlay.toast(i18n("core_video_too_long", limits.maxVideoSeconds))
            !tooLong
        }
        is AppResult.Failure -> { overlay.showError(graph.core.storage.explain(result.error)); emptyList() }
    }
}

private fun MediaLimits.toParams() = mapOf("images" to maxImages, "videos" to maxVideos, "total" to maxTotal, "seconds" to maxVideoSeconds, "bytes" to maxVideoBytes)

internal fun JSONObject.mediaLimits() = MediaLimits(optInt("images", 9), optInt("videos"), optInt("total", 9), optInt("seconds"), optLong("bytes", 200L * 1024 * 1024))
