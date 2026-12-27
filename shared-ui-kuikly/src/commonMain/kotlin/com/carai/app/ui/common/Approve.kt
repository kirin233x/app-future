package com.carai.app.ui.common

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.domain.AppGraph
import com.carai.app.domain.verify.Approval
import com.carai.app.uikit.components.OverlayController

/**
 * 高风险操作前：弹窗说明后果 → 验证指纹或面容，挂起到用户完成。返回 null 表示没同意（失败原因已经提示过）。
 * [target] 是准备好的操作（`vehicles.order(..)`、`scenes.order(..)`），执行时连同返回的 [Approval] 一起交回去。
 */
internal suspend fun OverlayController.approve(
    graph: AppGraph, target: Any, title: String, warning: String, reason: String, confirmText: String = i18n("ui_ok"),
): Approval? {
    if (!confirm(title, warning, confirmText = confirmText)) return null
    return when (val r = graph.approver.approve(target, reason)) {
        is AppResult.Success -> r.value
        is AppResult.Failure -> {
            if (r.error !is AppError.Cancelled) toast(r.error.userMessage)
            null
        }
    }
}
