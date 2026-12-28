package com.carai.app.domain.media

import com.carai.app.core.media.MediaAlbum
import com.carai.app.core.media.MediaAsset
import com.carai.app.core.media.MediaLibraryService
import com.carai.app.core.media.MediaLimits
import com.carai.app.core.media.PickedMedia
import com.carai.app.core.media.PickedVideo
import com.carai.app.core.paging.Page
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [album] 为 null 表示还没打开相册；[selected] 按选的先后排；[error] 可能是没有权限 */
data class MediaPickerState(
    val albums: List<MediaAlbum> = emptyList(),
    val album: MediaAlbum? = null,
    val limited: Boolean = false,
    val selected: List<MediaAsset> = emptyList(),
    val error: AppError? = null,
)

/** 照片和视频选择页：打开相册、切换相册、勾选、把选中的复制出来 */
class MediaPickerViewModel(val limits: MediaLimits, private val scope: CoroutineScope, private val library: MediaLibraryService) {
    private val _state = MutableStateFlow(MediaPickerState())
    val state: StateFlow<MediaPickerState> = _state.asStateFlow()

    /** 当前相册的内容；换相册时换成新的 */
    private val _assets = MutableStateFlow(paginator(""))
    val assets: StateFlow<Paginator<MediaAsset>> = _assets.asStateFlow()

    /** 刚拍的和已经复制出来的，不用再复制一次 */
    private val ready = HashMap<String, PickedMedia>()
    /** 刚拍的，每个相册都放在最前面，这样换了相册也能取消 */
    private var taken = emptyList<MediaAsset>()
    private var opening: Job? = null

    init { open() }

    /** 打开相册；没有权限时会申请。失败后重试、从系统设置回来也用它 */
    fun open() {
        opening?.cancel()
        _state.update { it.copy(error = null) }
        opening = scope.launch {
            library.albums(limits)
                .onSuccess { r ->
                    // 相册全空时系统可能一个都不给
                    val albums = r.albums.ifEmpty { listOf(MediaAlbum("", "", 0)) }
                    _state.update { s -> s.copy(albums = albums, album = albums.firstOrNull { it.id == s.album?.id } ?: albums.first(), limited = r.limited) }
                    show(_state.value.album!!)
                }
                .onFailure { e -> _state.update { it.copy(error = e) } }
        }
    }

    fun show(album: MediaAlbum) {
        _state.update { it.copy(album = album) }
        _assets.value = paginator(album.id).also { it.refresh() }
    }

    /** 选中或取消。返回不能选的原因，成功为 null。只能选一个时直接换成新选的 */
    fun toggle(asset: MediaAsset): String? {
        val selected = _state.value.selected
        val rest = when {
            asset in selected -> selected - asset
            limits.maxTotal == 1 -> emptyList()
            else -> selected
        }
        if (asset !in selected) limits.refuse(rest, asset)?.let { return it }
        _state.update { it.copy(selected = if (asset in selected) rest else rest + asset) }
        return null
    }

    /** 点下去会不会被拒绝，用来把选不了的变灰 */
    fun selectable(asset: MediaAsset): Boolean = _state.value.selected.let { asset in it || limits.refuse(if (limits.maxTotal == 1) emptyList() else it, asset) == null }

    /** 刚拍好的放在最前面并选中。返回没能选中的原因 */
    fun add(media: PickedMedia): String? {
        val asset = MediaAsset("taken:${media.path}", media.preview.ifNotEmpty { "file://$it" }, media is PickedVideo, (media as? PickedVideo)?.durationMs ?: 0)
        ready[asset.id] = media
        taken = listOf(asset) + taken
        _assets.value.update { listOf(asset) + it }
        return toggle(asset)
    }

    suspend fun chooseMore(): AppResult<Unit> = library.chooseMore().onSuccess { open() }

    /** 复制出来，预览视频和 [finish] 共用 */
    suspend fun export(asset: MediaAsset): AppResult<PickedMedia> =
        ready[asset.id]?.let { AppResult.Success(it) } ?: library.export(asset, limits).onSuccess { ready[asset.id] = it }

    /** 按选的顺序逐个复制。有一个失败就停下；再点一次从没完成的继续 */
    suspend fun finish(onProgress: (done: Int, total: Int) -> Unit): AppResult<List<PickedMedia>> {
        val chosen = _state.value.selected
        return AppResult.Success(chosen.mapIndexed { i, asset ->
            onProgress(i, chosen.size)
            when (val r = export(asset)) {
                is AppResult.Success -> r.value
                is AppResult.Failure -> return r
            }
        })
    }

    private fun paginator(albumId: String) = Paginator<MediaAsset>(scope, PAGE, keyOf = { it.id }) { key, size ->
        val offset = key?.toInt() ?: 0
        library.assets(albumId, limits, offset, size).map { Page(if (key == null) taken + it else it, if (it.size < size) null else (offset + size).toString()) }
    }

    private fun String.ifNotEmpty(transform: (String) -> String) = if (isEmpty()) "" else transform(this)

    private companion object { const val PAGE = 80 }
}
