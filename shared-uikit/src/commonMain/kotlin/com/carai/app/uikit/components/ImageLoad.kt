package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.carai.app.core.perf.ImagePrefetch
import com.carai.app.core.perf.ImageStats
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.page.LocalPageLoad
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.geometry.isSpecified
import kotlin.time.TimeSource

/** `AppImage` 的一次加载：计时、计入本页的图片指标，并让预取给屏幕上的图片让路 */
@Composable
internal fun rememberImageLoad(url: String, attempt: Int): ImageLoad {
    val stats = LocalPageLoad.current?.images
    val load = remember(url, attempt) { ImageLoad(url, stats, Kit.core.imagePrefetch) }
    DisposableEffect(load) { onDispose { load.leave() } }
    return load
}

internal class ImageLoad(private val url: String, private val stats: ImageStats?, private val prefetch: ImagePrefetch) {
    private var start = TimeSource.Monotonic.markNow()
    private var loading = false
    private var size: Size? = null

    fun started() {
        if (loading) return
        loading = true
        start = TimeSource.Monotonic.markNow()
        prefetch.visibleStarted()
    }

    /** 返回是不是很快就出来了，基本就是命中缓存 */
    fun loaded(image: Size): Boolean {
        val cost = start.elapsedNow().inWholeMilliseconds
        val fast = cost < INSTANT_MS
        if (size == null && image.isSpecified) {
            size = image
            stats?.loaded(cost, image.width.toInt(), image.height.toInt(), fast)
        }
        finish(ok = true)
        return fast
    }

    fun failed() {
        if (loading) stats?.failed(offline = !Kit.core.network.isOnline)
        finish(ok = false)
    }

    fun leave() {
        finish(ok = false)
        size?.let { stats?.gone(it.width.toInt(), it.height.toInt()) }
    }

    private fun finish(ok: Boolean) {
        if (!loading) return
        loading = false
        prefetch.visibleFinished(url, ok)
    }

    private companion object { const val INSTANT_MS = 80 }
}
