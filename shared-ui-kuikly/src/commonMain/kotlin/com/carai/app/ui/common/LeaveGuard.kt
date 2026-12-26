package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.tr
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.BackHandler
import kotlinx.coroutines.launch

/**
 * 表单页的离开确认：有没保存的内容时先问一句。系统返回键已经接好，返回值交给顶栏：
 * `AppTopBar("编辑地址", topInset, onBack = rememberLeaveGuard(dirty))`。保存成功后直接 `Router.back()`，不会再问。
 * 需要存草稿的页面（发帖、反馈）不用它。
 */
@Composable
internal fun rememberLeaveGuard(dirty: Boolean): () -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("leave_guard")
    val unsaved by rememberUpdatedState(dirty)
    val leave: () -> Unit = {
        scope.launch {
            if (!unsaved || overlay.confirm(tr("放弃修改？", "Discard changes?"), tr("改过的内容还没有保存", "Your changes haven't been saved"), confirmText = tr("放弃", "Discard"), cancelText = tr("继续编辑", "Keep editing"), destructive = true)) Router.back()
        }
    }
    BackHandler(leave)
    return leave
}
