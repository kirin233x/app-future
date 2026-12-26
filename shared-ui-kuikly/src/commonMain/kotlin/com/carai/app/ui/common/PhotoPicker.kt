package com.carai.app.ui.common

import com.carai.app.core.i18n.i18n
import com.carai.app.core.media.PickOptions
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.domain.AppGraph
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.icons.AppIcons

/** 让用户选拍照或相册，返回本地路径；取消返回空，失败已提示 */
internal suspend fun pickPhotos(graph: AppGraph, overlay: OverlayController, maxCount: Int): List<String> {
    val media = graph.core.media
    val result = when (overlay.actionSheet(listOf(SheetAction(i18n("common_choose_from_album"), icon = AppIcons.IMAGE), SheetAction(i18n("common_take_photo"), icon = AppIcons.CAMERA)))) {
        0 -> media.pickImages(PickOptions(maxCount = maxCount))
        1 -> media.takePhoto()
        else -> return emptyList()
    }
    return when (result) {
        is AppResult.Success -> result.value.map { it.path }
        is AppResult.Failure -> { if (result.error !is AppError.Cancelled) overlay.toast(result.error.userMessage); emptyList() }
    }
}
