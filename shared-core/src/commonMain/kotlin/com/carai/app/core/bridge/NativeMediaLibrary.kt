package com.carai.app.core.bridge

import com.carai.app.core.bridge.protocol.MediaProtocol
import com.carai.app.core.bridge.protocol.NativeException
import com.carai.app.core.media.MediaAlbum
import com.carai.app.core.media.MediaAlbums
import com.carai.app.core.media.MediaAsset
import com.carai.app.core.media.MediaException
import com.carai.app.core.media.MediaLibrary
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.PickedImage
import com.carai.app.core.media.PickedMedia
import com.carai.app.core.media.PickedVideo

/** 直接读相册（KRMediaModule 的 albums / albumItems / exportItem / chooseMore） */
class NativeMediaLibrary(private val channel: NativeChannel) : MediaLibrary {
    override suspend fun albums(images: Boolean, videos: Boolean): MediaAlbums = checked {
        val r = MediaProtocol.albums(channel, kinds(images, videos))
        MediaAlbums(r.albums.map { MediaAlbum(it.id, it.name, it.count, it.cover) }, r.limited)
    }

    override suspend fun assets(albumId: String, images: Boolean, videos: Boolean, offset: Int, limit: Int): List<MediaAsset> = checked {
        MediaProtocol.albumItems(channel, albumId, kinds(images, videos), offset, limit).items.map { MediaAsset(it.id, it.uri, it.video, it.durationMs, it.size) }
    }

    override suspend fun export(asset: MediaAsset, options: PickOptions, maxBytes: Long): PickedMedia = checked {
        val r = MediaProtocol.exportItem(channel, asset.id, options.maxSide, options.quality, maxBytes)
        if (asset.isVideo) PickedVideo(r.path, r.cover, r.width, r.height, r.durationMs, r.size, r.mimeType.ifEmpty { "video/mp4" })
        else PickedImage(r.path, r.width, r.height, r.size, r.mimeType.ifEmpty { "image/jpeg" })
    }

    override suspend fun chooseMore() = checked { MediaProtocol.chooseMore(channel) }

    private fun kinds(images: Boolean, videos: Boolean) = if (images && videos) "all" else if (videos) "video" else "image"

    private suspend fun <T> checked(action: suspend () -> T): T = try { action() } catch (e: NativeException) { throw MediaException(e.code, e.message.orEmpty()) }
}
