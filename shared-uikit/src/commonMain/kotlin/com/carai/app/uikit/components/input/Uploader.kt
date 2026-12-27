package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class UploadStatus { Waiting, Uploading, Paused, Done, Failed }

/** 上传列表里的一张图 */
@Stable
class UploadItem internal constructor(val id: Int, val localPath: String?, url: String?) {
    /** 上传成功后的服务端地址 */
    var url by mutableStateOf(url)
        internal set
    var status by mutableStateOf(if (url != null) UploadStatus.Done else UploadStatus.Waiting)
        internal set
    var progress by mutableStateOf(0f)
        internal set
    internal var job: Job? = null

    /** 显示用的图片地址 */
    val preview: String get() = localPath?.let(::localImageUrl) ?: url.orEmpty()
}

/**
 * 上传状态。[upload] 由页面注入（uikit 不认识业务接口）：收到本地路径，用 onProgress 汇报 0..1，返回服务端地址。
 * 同时最多传 [parallel] 张，其余排队。
 *
 * 上传由别处继续（离开页面也不停）时，还要给 [onPause]、[onRemove]：用户暂停、删除时告诉它，参数是本地路径。
 */
@Stable
class UploaderState(
    private val scope: CoroutineScope,
    val maxCount: Int,
    parallel: Int,
    private val onPause: ((path: String) -> Unit)?,
    private val onRemove: (path: String) -> Unit,
    private val upload: suspend (path: String, onProgress: (Float) -> Unit) -> AppResult<String>,
) {
    private val slots = Semaphore(parallel)
    private var nextId = 0
    private val list = mutableStateListOf<UploadItem>()

    val items: List<UploadItem> get() = list
    val remaining: Int get() = (maxCount - list.size).coerceAtLeast(0)
    val urls: List<String> get() = list.filter { it.status == UploadStatus.Done }.mapNotNull { it.url }

    /** 还有没传完的（提交前检查） */
    val isUploading: Boolean get() = list.any { it.status == UploadStatus.Uploading || it.status == UploadStatus.Waiting }
    val hasFailed: Boolean get() = list.any { it.status == UploadStatus.Failed }
    val hasPaused: Boolean get() = list.any { it.status == UploadStatus.Paused }
    val canPause: Boolean get() = onPause != null
    /** 还没有地址的图片的本地路径 */
    val unfinished: List<String> get() = list.filter { it.status != UploadStatus.Done }.mapNotNull { it.localPath }

    /** 加入新选的本地图片并开始上传，超出上限的忽略 */
    fun add(paths: List<String>) = paths.take(remaining).forEach { path -> UploadItem(nextId++, path, null).also { list += it; start(it) } }

    /** 恢复上次没传完的一张 */
    fun restore(path: String, paused: Boolean) {
        if (remaining == 0) return
        val item = UploadItem(nextId++, path, null).also { list += it }
        if (paused) item.status = UploadStatus.Paused else start(item)
    }

    /** 回显已有图片（编辑资料） */
    fun load(urls: List<String>) = urls.take(remaining).forEach { list += UploadItem(nextId++, null, it) }

    /** 失败的重试，暂停的继续 */
    fun retry(item: UploadItem) { if (item.status == UploadStatus.Failed || item.status == UploadStatus.Paused) start(item) }

    fun pause(item: UploadItem) {
        val notify = onPause ?: return
        if (item.status != UploadStatus.Uploading && item.status != UploadStatus.Waiting) return
        item.job?.cancel()
        item.status = UploadStatus.Paused
        notify(item.localPath ?: return)
    }

    fun remove(item: UploadItem) {
        item.job?.cancel()
        list.remove(item)
        item.localPath?.let(onRemove)
    }

    private fun start(item: UploadItem) {
        val path = item.localPath ?: return
        item.status = UploadStatus.Waiting
        item.progress = 0f
        item.job = scope.launch {
            slots.withPermit {
                item.status = UploadStatus.Uploading
                when (val r = upload(path) { item.progress = it.coerceIn(0f, 1f) }) {
                    is AppResult.Success -> { item.url = r.value; item.status = UploadStatus.Done }
                    is AppResult.Failure -> item.status = UploadStatus.Failed
                }
            }
        }
    }
}

@Composable
fun rememberUploaderState(
    maxCount: Int = 9,
    parallel: Int = 3,
    onPause: ((path: String) -> Unit)? = null,
    onRemove: (path: String) -> Unit = {},
    upload: suspend (path: String, onProgress: (Float) -> Unit) -> AppResult<String>,
): UploaderState {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(upload)
    return remember(maxCount, parallel) { UploaderState(scope, maxCount, parallel, onPause, onRemove) { path, progress -> latest(path, progress) } }
}

/**
 * 图片上传：缩略图网格 + 添加按钮，每张图上显示进度 / 失败重试 / 删除。
 * ```
 * val photos = rememberUploaderState(maxCount = 6) { path, progress -> graph.fileRepository.upload(path, progress) }
 * Uploader(photos, onPreview = { overlay.previewImages(photos.items.map { it.preview }, it) }) {
 *     scope.launch { core.media.pickImages(PickOptions(maxCount = photos.remaining)).onSuccess { photos.add(it.map { p -> p.path }) } }
 * }
 * ```
 * @param onAdd 点「添加」：由页面决定拍照还是选相册，拿到路径后调 [UploaderState.add]
 */
@Composable
fun Uploader(
    state: UploaderState,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    enabled: Boolean = true,
    addText: String = i18n("ui_add_image"),
    onPreview: (Int) -> Unit = {},
    onAdd: () -> Unit,
) {
    val cells = state.items.size + if (state.remaining > 0 && enabled) 1 else 0
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        (0 until cells).chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                for (c in 0 until columns) Box(Modifier.weight(1f)) {
                    val i = row.getOrNull(c) ?: return@Box
                    val item = state.items.getOrNull(i)
                    if (item == null) AddCell(addText, "${state.items.size}/${state.maxCount}", onAdd)
                    else key(item.id) { UploadCell(item, enabled, { state.remove(item) }) {
                            when (item.status) {
                                UploadStatus.Failed, UploadStatus.Paused -> state.retry(item)
                                UploadStatus.Done -> onPreview(i)
                                else -> if (state.canPause) state.pause(item) else onPreview(i)
                            }
                        } }
                }
            }
        }
    }
}

@Composable
private fun AddCell(text: String, count: String, onClick: () -> Unit) {
    Column(
        Modifier.pressable(onClick = onClick).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppIcon(AppIcons.CAMERA, size = AppDimens.iconL, tint = AppColors.textSecondary)
        Text(text, Modifier.padding(top = AppDimens.space1), maxLines = 1, style = textStyle(AppFonts.tiny, AppColors.textSecondary))
        Text(count, maxLines = 1, style = textStyle(AppFonts.tiny, AppColors.textHint))
    }
}

@Composable
private fun UploadCell(item: UploadItem, enabled: Boolean, onRemove: () -> Unit, onClick: () -> Unit) {
    val stopped = item.status == UploadStatus.Failed || item.status == UploadStatus.Paused
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(AppDimens.radiusSmall)).a11y(i18n("ui_photo")).plainClick(onClick = onClick)) {
        AppImage(item.preview, Modifier.fillMaxSize())
        if (item.status != UploadStatus.Done) Column(
            Modifier.fillMaxSize().background(AppColors.mask),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (stopped) {
                val paused = item.status == UploadStatus.Paused
                AppIcon(if (paused) AppIcons.PLAY else AppIcons.REFRESH, tint = Color.White)
                Text(if (paused) i18n("ui_paused") else i18n("ui_retry"), Modifier.padding(top = AppDimens.space1), style = textStyle(AppFonts.tiny, Color.White))
            } else {
                val p by animateFloatAsState(item.progress, tween(AppMotion.NORMAL))
                Canvas(Modifier.size(AppDimens.iconL)) {
                    val w = 2.5.dp.toPx()
                    drawCircle(Color.White.copy(alpha = 0.3f), size.minDimension / 2 - w / 2, style = Stroke(w))
                    drawArc(Color.White, -90f, 360f * p, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                }
                Text(if (item.status == UploadStatus.Waiting) i18n("ui_waiting") else "${(item.progress * 100).roundToInt()}%", Modifier.padding(top = AppDimens.space1), style = textStyle(AppFonts.tiny, Color.White))
            }
        }
        if (enabled) Box(
            Modifier.align(Alignment.TopEnd).a11y(i18n("ui_remove")).plainClick(onClick = onRemove).padding(AppDimens.space1).size(18.dp).clip(CircleShape).background(Color(0x8C000000)),
            contentAlignment = Alignment.Center,
        ) { AppIcon(AppIcons.CLOSE, size = 10.dp, tint = Color.White) }
    }
}
