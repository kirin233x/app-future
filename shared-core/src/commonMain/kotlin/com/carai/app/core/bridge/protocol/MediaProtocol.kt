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

    /** 直接读相册，要先有相册权限。鸿蒙不支持，固定返回 unsupported */
    suspend fun albums(native: NativeChannel, kinds: String): Albums {
        val r = native.await(MODULE, "albums", nativeArgs("kinds" to kinds))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Albums(r)
    }

    class Albums(r: NativeResult) {
        val albums: List<AlbumsItem> = r.listField("albums", ::AlbumsItem)
        val limited: Boolean = r.boolField("limited", false)  // 用户只允许看一部分
    }

    class AlbumsItem(r: NativeResult) {
        val id: String = r.stringField("id")  // 空 = 全部，排在第一个
        val name: String = r.stringField("name")  // 「全部」不给名字，由界面显示
        val count: Int = r.intField("count")
        val cover: String = r.stringField("cover", "")  // 最新一张的地址
    }

    object AlbumsErrors {
        const val UNSUPPORTED = "unsupported"  // 系统不支持
        const val DENIED = "denied"  // 没有相册权限
        const val IO = "io"  // 读取失败
    }

    /** 相册里的内容，新的在前 */
    suspend fun albumItems(native: NativeChannel, album: String, kinds: String, offset: Int, limit: Int): AlbumItems {
        val r = native.await(MODULE, "albumItems", nativeArgs("album" to album, "kinds" to kinds, "offset" to offset, "limit" to limit))
        if (!r.ok) throw NativeException(r.code, r.message)
        return AlbumItems(r)
    }

    class AlbumItems(r: NativeResult) {
        val items: List<AlbumItemsItem> = r.listField("items", ::AlbumItemsItem)
    }

    class AlbumItemsItem(r: NativeResult) {
        val id: String = r.stringField("id")
        val uri: String = r.stringField("uri")  // 缩略图地址，交给图片组件显示：Android `content://`，iOS `ph://`
        val video: Boolean = r.boolField("video")
        val durationMs: Long = r.longField("durationMs", 0L)
        val size: Long = r.longField("size", 0L)  // iOS 取不到，为 0
    }

    object AlbumItemsErrors {
        const val UNSUPPORTED = "unsupported"  // 系统不支持
        const val DENIED = "denied"  // 没有相册权限
        const val IO = "io"  // 读取失败
    }

    /** 复制一个到缓存目录 `picked/`：照片压缩转正，视频原样。iOS 会先从 iCloud 下载 */
    suspend fun exportItem(native: NativeChannel, id: String, maxSide: Int, quality: Int, maxBytes: Long): ExportItem {
        val r = native.await(MODULE, "exportItem", nativeArgs("id" to id, "maxSide" to maxSide, "quality" to quality, "maxBytes" to maxBytes))
        if (!r.ok) throw NativeException(r.code, r.message)
        return ExportItem(r)
    }

    class ExportItem(r: NativeResult) {
        val path: String = r.stringField("path")
        val cover: String = r.stringField("cover", "")  // 视频第一帧
        val width: Int = r.intField("width", 0)
        val height: Int = r.intField("height", 0)
        val durationMs: Long = r.longField("durationMs", 0L)
        val size: Long = r.longField("size", 0L)
        val mimeType: String = r.stringField("mimeType", "")
    }

    object ExportItemErrors {
        const val UNSUPPORTED = "unsupported"  // 系统不支持
        const val IO = "io"  // 读取失败或已被删除
        const val TOO_LARGE = "too_large"  // 视频太大
    }

    /** 只允许了一部分照片时，再弹一次系统的选择框，关掉后回调 */
    suspend fun chooseMore(native: NativeChannel): Unit {
        val r = native.await(MODULE, "chooseMore", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object ChooseMoreErrors {
        const val UNSUPPORTED = "unsupported"  // 系统不支持
        const val UNAVAILABLE = "unavailable"  // 页面未就绪
    }
}
