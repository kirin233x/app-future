package com.carai.app.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.media.MediaAlbum
import com.carai.app.core.media.MediaAsset
import com.carai.app.core.result.AppError
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.media.MediaPickerState
import com.carai.app.domain.media.MediaPickerViewModel
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.captureMedia
import com.carai.app.ui.common.mediaLimits
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ContentCover
import com.carai.app.uikit.components.CoverTransition
import com.carai.app.uikit.components.ErrorView
import com.carai.app.uikit.components.ExceptionType
import com.carai.app.uikit.components.ExceptionView
import com.carai.app.uikit.components.ImagePreview
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.media.MediaTile
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.PagingGrid
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.adaptiveColumns
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.OnPageResume
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/**
 * 选照片和视频，直接读系统相册。业务页面不直接打开它，用 `pickMedia` / `pickPhotos`。
 * 点右上角的圈选中，点画面看大图。关闭时返回 `List<PickedMedia>`，没选返回空。
 */
@Page(Pages.MEDIA_PICKER)
internal class MediaPickerPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val limits = remember { params.mediaLimits() }
        val vm = rememberViewModel { MediaPickerViewModel(limits, it, graph.core.mediaLibrary) }
        val state by vm.state.collectAsState()
        var choosingAlbum by remember { mutableStateOf(false) }
        var preview by remember { mutableStateOf<Pair<List<MediaAsset>, Int>?>(null) }

        fun toggle(asset: MediaAsset) { vm.toggle(asset)?.let(overlay::toast) }

        /** 视频要先复制出来才能播放 */
        fun play(asset: MediaAsset) {
            scope.launch {
                overlay.withLoading { vm.export(asset) }
                    .onSuccess { Router.push(Pages.VIDEO, mapOf("url" to localImageUrl(it.path), "portrait" to true)) }
                    .onFailure { overlay.showError(it) }
            }
        }

        fun show(assets: List<MediaAsset>, asset: MediaAsset) {
            if (asset.isVideo) play(asset) else assets.filter { !it.isVideo }.let { preview = it to it.indexOf(asset) }
        }

        fun capture() {
            scope.launch { captureMedia(graph, overlay, limits).forEach { taken -> vm.add(taken)?.let(overlay::toast) } }
        }

        // 从系统设置回来后自动重新读取。只在去过设置时才读，否则权限弹窗关掉也会触发，变成反复弹
        var inSettings by remember { mutableStateOf(false) }
        OnPageResume { if (inSettings) { inSettings = false; vm.open() } }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(
                if (limits.maxVideos == 0) i18n("common_choose_photos") else if (limits.maxImages == 0) i18n("common_choose_videos") else i18n("common_choose_media"), topInset,
                actions = listOf(TopBarAction(i18n("common_take_photo"), AppIcons.CAMERA, onClick = ::capture)),
            )
            val error = state.error
            Box(Modifier.weight(1f)) {
                when {
                    error is AppError.PermissionDenied -> NoAccess(error.permanent, vm::open) { inSettings = true; graph.core.permissions.openAppSettings() }
                    error != null -> ErrorView(error, onRetry = vm::open)
                    else -> Column {
                        state.album?.let { AlbumBar(it, state.albums.size > 1) { choosingAlbum = true } }
                        if (state.limited) NoticeBar(i18n("common_media_limited"), icon = AppIcons.IMAGE, scroll = false, onClick = { scope.launch { vm.chooseMore().onFailure { overlay.showError(it) } } })
                        AssetGrid(vm, state, ::toggle, ::show)
                    }
                }
            }
            if (error == null) DoneBar(vm, state.selected, bottomInset) { state.selected.first().let { show(state.selected, it) } }
        }

        AlbumSheet(choosingAlbum, state, bottomInset, { choosingAlbum = false }) { vm.show(it) }
        preview?.let { (assets, index) ->
            ContentCover(true, { preview = null }, CoverTransition.FADE) {
                ImagePreview(assets.map { it.uri }, index) { preview = null }
            }
        }
    }
}

/** 没有相册权限：还能再问的直接问，已经关掉的去系统设置 */
@Composable
private fun NoAccess(permanent: Boolean, onAsk: () -> Unit, onSettings: () -> Unit) = ExceptionView(
    ExceptionType.NO_PERMISSION, title = i18n("common_media_no_access"), description = i18n("common_media_no_access_hint"),
    actionText = if (permanent) i18n("common_open_settings") else i18n("common_allow_access"), onAction = if (permanent) onSettings else onAsk,
)

@Composable
private fun AlbumBar(album: MediaAlbum, canSwitch: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.a11y(albumName(album)).plainClick(enabled = canSwitch, onClick = onClick).fillMaxWidth().padding(horizontal = AppDimens.pagePadding, vertical = AppDimens.space3),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
    ) {
        Text(albumName(album), color = AppColors.textPrimary, fontSize = AppFonts.body, maxLines = 1)
        if (canSwitch) AppIcon(AppIcons.ARROW_DOWN, size = AppDimens.iconS, tint = AppColors.textSecondary)
    }
}

@Composable
private fun AssetGrid(vm: MediaPickerViewModel, state: MediaPickerState, onToggle: (MediaAsset) -> Unit, onShow: (List<MediaAsset>, MediaAsset) -> Unit) {
    val assets by vm.assets.collectAsState()
    PagingGrid(
        assets, adaptiveColumns(110.dp, max = 8).coerceAtLeast(3), key = { it.id }, contentPadding = PaddingValues(GAP), spacing = GAP,
        emptyText = if (vm.limits.maxImages == 0) i18n("common_no_videos") else i18n("common_no_photos"), cover = { it.uri },
    ) { asset ->
        MediaTile(asset.uri, state.selected.indexOf(asset) + 1, videoMs = asset.durationMs.takeIf { asset.isVideo }, enabled = vm.selectable(asset), onToggle = { onToggle(asset) }) { onShow(assets.state.value.items, asset) }
    }
}

/** 预览、完成。复制时按钮上显示进度，失败后再点从没完成的继续 */
@Composable
private fun DoneBar(vm: MediaPickerViewModel, selected: List<MediaAsset>, bottomInset: Float, onPreview: () -> Unit) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    BottomActionBar(bottomInset) {
        AppButton(i18n("common_preview"), variant = ButtonVariant.Text, size = ButtonSize.Medium, enabled = selected.isNotEmpty() && progress == null, onClick = onPreview)
        Box(Modifier.weight(1f))
        val p = progress
        AppButton(
            if (p != null) i18n("common_exporting", p.first + 1, p.second) else i18n("common_done_count", selected.size, vm.limits.maxTotal),
            size = ButtonSize.Medium, enabled = selected.isNotEmpty(), loading = p != null,
        ) {
            scope.launch {
                vm.finish { done, total -> progress = done to total }
                    .onSuccess { Router.back(it) }
                    .onFailure { overlay.showError(it) }
                progress = null
            }
        }
    }
}

@Composable
private fun AlbumSheet(visible: Boolean, state: MediaPickerState, bottomInset: Float, onDismiss: () -> Unit, onChoose: (MediaAlbum) -> Unit) {
    AppBottomSheet(visible, onDismiss, title = i18n("common_albums"), bottomInset = bottomInset) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding)) {
            items(state.albums, key = { it.id }) { album ->
                ListItem(
                    albumName(album), "${album.count}", showArrow = false, onClick = { onChoose(album); onDismiss() },
                    leading = { AppImage(album.coverUri, Modifier.size(52.dp), shape = RoundedCornerShape(AppDimens.radiusSmall)) },
                    trailing = if (album.id == state.album?.id) ({ AppIcon(AppIcons.CHECK, size = AppDimens.iconM, tint = AppColors.brand) }) else null,
                )
            }
        }
    }
}

private fun albumName(album: MediaAlbum) = album.name.ifEmpty { i18n("common_all") }

private val GAP = 2.dp
