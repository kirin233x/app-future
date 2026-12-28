package com.carai.app.core.media

import com.carai.app.core.i18n.i18n
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import kotlin.coroutines.cancellation.CancellationException

/** 图片来源 */
enum class MediaSource(val id: String) { ALBUM("album"), CAMERA("camera") }

/**
 * 选图参数。原生侧会把图片**压缩并修正方向**后写到缓存目录，返回本地路径，可直接用于上传：
 * `MultipartPart.file("file", picked.path, ...)`。
 * @param maxCount 相册最多选几张（相机固定 1 张）
 * @param maxSide 长边像素上限（0 = 不缩放）
 * @param quality JPEG 质量 1..100
 */
data class PickOptions(
    val source: MediaSource = MediaSource.ALBUM,
    val maxCount: Int = 1,
    val maxSide: Int = 1920,
    val quality: Int = 80,
)

/** 选中的照片或视频，已经是 App 缓存目录里的文件 */
sealed interface PickedMedia {
    val path: String
    /** 显示用的图片路径，视频是封面，可能为空 */
    val preview: String
}

/** 选中的图片（已压缩的本地文件） */
data class PickedImage(
    override val path: String,
    val width: Int,
    val height: Int,
    val size: Long,
    val mimeType: String = "image/jpeg",
) : PickedMedia {
    override val preview: String get() = path
}

/**
 * 选视频参数。视频原样复制到缓存目录，不压缩，所以要限制大小。
 * @param maxCount 相册最多选几个（拍摄固定 1 个）
 * @param maxBytes 单个视频的大小上限，超过时返回失败
 * @param maxSeconds 拍摄时长上限；相册里的不限制，需要时自己判断 [PickedVideo.durationMs]
 */
data class VideoPickOptions(
    val source: MediaSource = MediaSource.ALBUM,
    val maxCount: Int = 1,
    val maxBytes: Long = 200L * 1024 * 1024,
    val maxSeconds: Int = 60,
)

/** 选中的视频。[coverPath] 是第一帧的图片，取不到时为空 */
data class PickedVideo(
    override val path: String,
    val coverPath: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val size: Long,
    val mimeType: String = "video/mp4",
) : PickedMedia {
    override val preview: String get() = coverPath
}

class MediaException(val code: String, message: String) : Exception(message)

/** SPI：原生 KRMediaModule。用户取消返回空列表；失败抛 [MediaException] */
interface MediaPicker {
    suspend fun pickImages(options: PickOptions): List<PickedImage>
    suspend fun pickVideos(options: VideoPickOptions): List<PickedVideo>
    /** 把本地图片存进系统相册；用户在系统弹窗里取消返回 false，失败抛 [MediaException] */
    suspend fun saveToAlbum(path: String): Boolean
}

/**
 * 业务门面：拍照会先申请相机权限；相册用系统照片选择器（Android Photo Picker / iOS PHPicker / 鸿蒙 PhotoViewPicker），
 * 不需要相册权限。用户取消返回 `AppError.Cancelled`。
 */
class MediaService(private val picker: MediaPicker, private val permissions: PermissionManager) {
    suspend fun pickImages(options: PickOptions = PickOptions()): AppResult<List<PickedImage>> {
        val granted = ensureCamera(options.source)
        if (granted is AppResult.Failure) return granted
        val opts = options.copy(
            maxCount = if (options.source == MediaSource.CAMERA) 1 else options.maxCount.coerceIn(1, 9),
            quality = options.quality.coerceIn(1, 100),
        )
        return attempt(i18n("core_pick_images_failed")) {
            val list = picker.pickImages(opts)
            if (list.isEmpty()) AppResult.Failure(AppError.Cancelled()) else AppResult.Success(list)
        }
    }

    /** 选视频或拍视频。上传用 `graph.uploads` 或 `HttpClient.upload`，大文件要给用户看进度 */
    suspend fun pickVideos(options: VideoPickOptions = VideoPickOptions()): AppResult<List<PickedVideo>> {
        val granted = ensureCamera(options.source)
        if (granted is AppResult.Failure) return granted
        val opts = options.copy(maxCount = if (options.source == MediaSource.CAMERA) 1 else options.maxCount.coerceIn(1, 9))
        return attempt(i18n("core_pick_videos_failed")) {
            val list = try {
                picker.pickVideos(opts)
            } catch (e: MediaException) {
                if (e.code != "too_large") throw e
                return AppResult.Failure(AppError.Platform(e.code, i18n("core_video_too_large", Formats.fileSize(opts.maxBytes))))
            }
            if (list.isEmpty()) AppResult.Failure(AppError.Cancelled()) else AppResult.Success(list)
        }
    }

    private suspend fun ensureCamera(source: MediaSource): AppResult<Unit> =
        if (source == MediaSource.CAMERA) permissions.require(Permission.CAMERA) else AppResult.Success(Unit)

    /**
     * 保存本地图片到系统相册（分享海报、帖子大图）。网络图片先用 `HttpClient.download` 存成文件。
     * 权限由系统处理：Android 10+ 不需要，iOS 首次会询问「仅添加」，鸿蒙每次弹系统确认框。
     */
    suspend fun saveToAlbum(path: String): AppResult<Unit> = attempt(i18n("core_save_failed")) {
        if (picker.saveToAlbum(path)) AppResult.Success(Unit) else AppResult.Failure(AppError.Cancelled())
    }

    private inline fun <T> attempt(fallback: String, block: () -> AppResult<T>): AppResult<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: MediaException) {
        AppResult.Failure(AppError.Platform(e.code, e.message ?: fallback))
    } catch (e: Throwable) {
        AppResult.Failure(AppError.Unknown(e.message ?: fallback, e))
    }

    suspend fun takePhoto(maxSide: Int = 1920, quality: Int = 80) =
        pickImages(PickOptions(MediaSource.CAMERA, 1, maxSide, quality))
}

/** 单测 / 预览：返回固定图片；[cancel] = true 模拟用户取消 */
class FakeMediaPicker(
    var images: List<PickedImage> = listOf(PickedImage("/tmp/fake.jpg", 1080, 1440, 204_800)),
    var cancel: Boolean = false,
) : MediaPicker {
    var lastOptions: PickOptions? = null
    var videos = listOf(PickedVideo("/tmp/fake.mp4", "/tmp/fake.jpg", 1920, 1080, 8_000, 4_096_000))
    val saved = mutableListOf<String>()
    override suspend fun pickVideos(options: VideoPickOptions): List<PickedVideo> {
        if (videos.any { it.size > options.maxBytes }) throw MediaException("too_large", "too_large")
        return if (cancel) emptyList() else videos.take(options.maxCount)
    }
    override suspend fun saveToAlbum(path: String): Boolean = !cancel.also { if (!it) saved += path }
    override suspend fun pickImages(options: PickOptions): List<PickedImage> {
        lastOptions = options
        return if (cancel) emptyList() else images.take(options.maxCount)
    }
}
