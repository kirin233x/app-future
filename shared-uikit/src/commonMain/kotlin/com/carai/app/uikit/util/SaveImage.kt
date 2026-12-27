package com.carai.app.uikit.util

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.CacheDirs
import com.carai.app.core.storage.Paths
import com.carai.app.core.util.Ids

/** 把图片存进系统相册。[url] 可以是网络图片（先下载到缓存目录，存完删除）或 `file://` 本地图片 */
suspend fun CoreGraph.saveImageToAlbum(url: String): AppResult<Unit> {
    if (!url.startsWith("http")) return media.saveToAlbum(url.removePrefix("file://"))
    val ext = Paths.extension(url.substringBefore('?')).lowercase().takeIf { it in IMAGE_EXTENSIONS } ?: "jpg"
    val target = Paths.join(files.cacheDir, CacheDirs.DOWNLOAD, "${Ids.short()}.$ext")
    return when (val r = httpClient(HttpConfig()).download(url, target)) {
        is AppResult.Success -> try { media.saveToAlbum(r.value) } finally { files.delete(target) }
        is AppResult.Failure -> AppResult.Failure(storage.explain(r.error)).also { files.delete(target) }
    }
}

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")
