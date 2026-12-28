package com.carai.app.core.media

import com.carai.app.core.i18n.i18n
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.util.Formats
import kotlin.coroutines.cancellation.CancellationException

/** 相册里的一张照片或一个视频，还没有复制出来。[uri] 直接给 `AppImage` 显示缩略图；[size] 为 0 表示系统没给 */
data class MediaAsset(val id: String, val uri: String, val isVideo: Boolean = false, val durationMs: Long = 0, val size: Long = 0)

/** [id] 为空表示全部，这时 [name] 也为空，由界面命名。[coverUri] 是最新的一张 */
data class MediaAlbum(val id: String, val name: String, val count: Int, val coverUri: String = "")

/** [limited]：用户只允许看一部分照片，要给「选择更多」的入口 */
data class MediaAlbums(val albums: List<MediaAlbum>, val limited: Boolean = false)

/**
 * 一次选择的限制，规则只写在这里：选择页据此提示，业务不用再检查。
 * @param maxVideos 0 = 不能选视频；同理 [maxImages] 为 0 只能选视频
 * @param maxTotal 照片和视频加起来的上限
 * @param maxVideoSeconds 0 = 不限
 */
data class MediaLimits(
    val maxImages: Int = 9,
    val maxVideos: Int = 0,
    val maxTotal: Int = maxImages + maxVideos,
    val maxVideoSeconds: Int = 0,
    val maxVideoBytes: Long = 200L * 1024 * 1024,
) {
    /** 不能再选 [next] 的原因，可以选时为 null */
    fun refuse(selected: List<MediaAsset>, next: MediaAsset): String? = when {
        next.isVideo && maxVideoSeconds > 0 && next.durationMs / 1000 > maxVideoSeconds -> i18n("core_video_too_long", maxVideoSeconds)
        next.isVideo && next.size > maxVideoBytes -> i18n("core_video_too_large", Formats.fileSize(maxVideoBytes))
        next.isVideo && selected.count { it.isVideo } >= maxVideos -> i18n("core_max_videos", maxVideos)
        !next.isVideo && selected.count { !it.isVideo } >= maxImages -> i18n("core_max_photos", maxImages)
        selected.size >= maxTotal -> i18n("core_max_media", maxTotal)
        else -> null
    }
}

/** SPI：直接读系统相册。只有 Android、iOS 有；鸿蒙普通应用拿不到读相册的权限，用系统选择器。失败抛 [MediaException] */
interface MediaLibrary {
    suspend fun albums(images: Boolean, videos: Boolean): MediaAlbums
    /** 新的在前 */
    suspend fun assets(albumId: String, images: Boolean, videos: Boolean, offset: Int, limit: Int): List<MediaAsset>
    /** 复制到缓存目录：照片压缩转正，视频原样；iCloud 上的会先下载 */
    suspend fun export(asset: MediaAsset, options: PickOptions, maxBytes: Long): PickedMedia
    /** 只允许了一部分照片时，再弹一次系统的选择框。用户关掉后返回 */
    suspend fun chooseMore()
}

/** 直接读相册的门面，选择页（`Pages.MEDIA_PICKER`）用。业务页面不直接用它，用 `pickMedia` / `pickPhotos` */
class MediaLibraryService(private val library: MediaLibrary?, private val permissions: PermissionManager) {
    /** false = 这个系统不支持，用系统选择器 */
    val available: Boolean get() = library != null

    suspend fun albums(limits: MediaLimits): AppResult<MediaAlbums> =
        permissions.require(Permission.PHOTOS).flatMap { attempt { it.albums(limits.maxImages > 0, limits.maxVideos > 0) } }

    suspend fun assets(albumId: String, limits: MediaLimits, offset: Int, limit: Int): AppResult<List<MediaAsset>> =
        attempt { it.assets(albumId, limits.maxImages > 0, limits.maxVideos > 0, offset, limit) }

    suspend fun export(asset: MediaAsset, limits: MediaLimits): AppResult<PickedMedia> = attempt(limits) { it.export(asset, PickOptions(), limits.maxVideoBytes) }

    suspend fun chooseMore(): AppResult<Unit> = attempt { it.chooseMore() }

    private suspend fun <T> attempt(limits: MediaLimits? = null, action: suspend (MediaLibrary) -> T): AppResult<T> = try {
        AppResult.Success(action(library ?: throw MediaException("unsupported", i18n("core_album_failed"))))
    } catch (e: CancellationException) {
        throw e
    } catch (e: MediaException) {
        AppResult.Failure(AppError.Platform(e.code, if (e.code == "too_large" && limits != null) i18n("core_video_too_large", Formats.fileSize(limits.maxVideoBytes)) else i18n("core_album_failed")))
    }
}

/** 单测 / 预览：[assets] 新的在前，「视频」相册只有视频 */
class FakeMediaLibrary(
    var assets: List<MediaAsset> = List(60) { i -> MediaAsset("a$i", "https://picsum.photos/seed/album$i/300/300", isVideo = i % 7 == 3, durationMs = if (i % 7 == 3) 8_000L + i * 1_000 else 0) },
    var limited: Boolean = false,
) : MediaLibrary {
    var choseMore = 0
    /** 导出这个 id 时失败 */
    var broken: String? = null
    val exported = mutableListOf<String>()

    private fun pick(albumId: String, images: Boolean, videos: Boolean) = assets.filter { (if (it.isVideo) videos else images) && (albumId != "videos" || it.isVideo) }

    override suspend fun albums(images: Boolean, videos: Boolean) = MediaAlbums(
        listOf("" to "", "videos" to "视频").map { (id, name) -> pick(id, images, videos).let { MediaAlbum(id, name, it.size, it.firstOrNull()?.uri.orEmpty()) } }.filter { it.count > 0 }, limited,
    )
    override suspend fun assets(albumId: String, images: Boolean, videos: Boolean, offset: Int, limit: Int) = pick(albumId, images, videos).drop(offset).take(limit)
    override suspend fun export(asset: MediaAsset, options: PickOptions, maxBytes: Long): PickedMedia {
        if (asset.id == broken) throw MediaException("io", "broken")
        exported += asset.id
        return if (asset.isVideo) PickedVideo("/tmp/${asset.id}.mp4", "/tmp/${asset.id}.jpg", 1920, 1080, asset.durationMs, 4_096_000) else PickedImage("/tmp/${asset.id}.jpg", 1080, 1440, 204_800)
    }
    override suspend fun chooseMore() { choseMore++ }
}
