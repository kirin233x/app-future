// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRMediaModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs

internal object MediaProtocol {
    const val MODULE = "KRMediaModule"
    const val VERSION = 1

    suspend fun pickImages(native: NativeChannel, source: String, maxCount: Int, maxSide: Int, quality: Int): PickImages {
        val r = native.await(MODULE, "pickImages", nativeArgs("source" to source, "maxCount" to maxCount, "maxSide" to maxSide, "quality" to quality))
        if (!r.ok) throw NativeException(r.code, r.message)
        return PickImages(r)
    }

    class PickImages(r: NativeResult) {
        val images: List<PickImagesItem> = r.listField("images", ::PickImagesItem)
    }

    class PickImagesItem(r: NativeResult) {
        val path: String = r.stringField("path")  // App 缓存目录 `picked/` 里的文件
        val width: Int = r.intField("width", 0)  // 像素，已按方向转正
        val height: Int = r.intField("height", 0)
        val size: Long = r.longField("size", 0L)
        val mimeType: String = r.stringField("mimeType", "image/jpeg")
    }

    object PickImagesErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val UNAVAILABLE = "unavailable"  // 没有相机、相册应用或页面未就绪
        const val IO = "io"  // 读写失败
    }

    suspend fun pickVideos(native: NativeChannel, source: String, maxCount: Int, maxBytes: Long, maxSeconds: Int): PickVideos {
        val r = native.await(MODULE, "pickVideos", nativeArgs("source" to source, "maxCount" to maxCount, "maxBytes" to maxBytes, "maxSeconds" to maxSeconds))
        if (!r.ok) throw NativeException(r.code, r.message)
        return PickVideos(r)
    }

    class PickVideos(r: NativeResult) {
        val videos: List<PickVideosItem> = r.listField("videos", ::PickVideosItem)
    }

    class PickVideosItem(r: NativeResult) {
        val path: String = r.stringField("path")  // App 缓存目录 `picked/` 里的文件
        val cover: String = r.stringField("cover", "")  // 第一帧，取不到时为空
        val width: Int = r.intField("width", 0)  // 像素，已按方向转正
        val height: Int = r.intField("height", 0)
        val durationMs: Long = r.longField("durationMs", 0L)
        val size: Long = r.longField("size", 0L)
        val mimeType: String = r.stringField("mimeType", "video/mp4")
    }

    object PickVideosErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val UNAVAILABLE = "unavailable"  // 没有相机、相册应用或页面未就绪
        const val IO = "io"  // 读写失败
        const val TOO_LARGE = "too_large"  // 视频太大
    }

    /** 保存一张图片 */
    suspend fun saveToAlbum(native: NativeChannel, path: String): Unit {
        val r = native.await(MODULE, "saveToAlbum", nativeArgs("path" to path))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object SaveToAlbumErrors {
        const val CANCELLED = "cancelled"  // 用户取消
        const val DENIED = "denied"  // 没有相册权限
        const val UNAVAILABLE = "unavailable"  // 页面未就绪
        const val IO = "io"  // 读写失败
    }
}
