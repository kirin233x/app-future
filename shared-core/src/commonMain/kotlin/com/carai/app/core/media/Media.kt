package com.carai.app.core.media

import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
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

/** 选中的图片（已压缩的本地文件） */
data class PickedImage(
    val path: String,
    val width: Int,
    val height: Int,
    val size: Long,
    val mimeType: String = "image/jpeg",
)

class MediaException(val code: String, message: String) : Exception(message)

/** SPI：原生 KRMediaModule。用户取消返回空列表；失败抛 [MediaException] */
interface MediaPicker {
    suspend fun pickImages(options: PickOptions): List<PickedImage>
}

/**
 * 业务门面：拍照会先申请相机权限；相册用系统照片选择器（Android Photo Picker / iOS PHPicker / 鸿蒙 PhotoViewPicker），
 * 不需要相册权限。用户取消返回 `AppError.Cancelled`。
 */
class MediaService(private val picker: MediaPicker, private val permissions: PermissionManager) {
    suspend fun pickImages(options: PickOptions = PickOptions()): AppResult<List<PickedImage>> {
        if (options.source == MediaSource.CAMERA) {
            val granted = permissions.require(Permission.CAMERA)
            if (granted is AppResult.Failure) return granted
        }
        val opts = options.copy(
            maxCount = if (options.source == MediaSource.CAMERA) 1 else options.maxCount.coerceIn(1, 9),
            quality = options.quality.coerceIn(1, 100),
        )
        return try {
            val list = picker.pickImages(opts)
            if (list.isEmpty()) AppResult.Failure(AppError.Cancelled()) else AppResult.Success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: MediaException) {
            AppResult.Failure(AppError.Platform(e.code, e.message ?: "选择图片失败"))
        } catch (e: Throwable) {
            AppResult.Failure(AppError.Unknown(e.message ?: "选择图片失败", e))
        }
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
    override suspend fun pickImages(options: PickOptions): List<PickedImage> {
        lastOptions = options
        return if (cancel) emptyList() else images.take(options.maxCount)
    }
}
