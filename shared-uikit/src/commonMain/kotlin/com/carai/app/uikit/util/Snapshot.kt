package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.carai.app.core.CoreGraph
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.CacheDirs
import com.carai.app.core.storage.Paths
import com.carai.app.core.util.Ids
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 把一块界面存成图片：
 * ```
 * val snapshot = rememberSnapshotState()
 * SharePoster(link, Modifier.snapshotTarget(snapshot))
 * snapshot.capture(core).onSuccess { path -> … }
 * ```
 * 那块界面必须已经显示出来；里面的网络图片要先下载成 `file://`，否则 Android 上存不下来。
 */
@Stable
class SnapshotState internal constructor() {
    internal var view: DeclarativeBaseView<*, *>? = null

    /** 返回 PNG 文件路径，在 `cacheDir/share`，过期自动清理 */
    suspend fun capture(core: CoreGraph): AppResult<String> {
        val target = view ?: return failed("not_attached")
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine<JSONObject?> { cont ->
                target.toImage(DeclarativeBaseView.ImageType.FILE) { if (cont.isActive) cont.resume(it) }
            }
        } ?: return failed("timeout")
        val temp = result.optString("data").removePrefix("file://")
        if (result.optInt("code", -1) != 0 || temp.isEmpty()) return failed(result.optString("message"))
        val dir = Paths.join(core.files.cacheDir, CacheDirs.SHARE).also { core.files.mkdirs(it) }
        val path = Paths.join(dir, "${Ids.short()}.png")
        return if (core.files.move(temp, path)) AppResult.Success(path) else failed("move")
    }

    private fun failed(reason: String) = AppResult.Failure(AppError.Platform("snapshot_$reason", i18n("ui_share_poster_failed")))

    private companion object { const val TIMEOUT_MS = 10_000L }
}

@Composable
fun rememberSnapshotState(): SnapshotState = remember { SnapshotState() }

fun Modifier.snapshotTarget(state: SnapshotState): Modifier = nativeRef { state.view = this }
