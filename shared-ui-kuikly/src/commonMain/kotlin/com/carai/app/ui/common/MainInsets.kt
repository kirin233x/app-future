package com.carai.app.ui.common

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.components.overlay.OverlayAnchor
import com.tencent.kuikly.compose.ui.unit.dp

/** 主页 Tab 内容的安全区。内容铺到屏幕底部，列表用 [bottom] 做底部内边距，最后一项不会被悬浮 TabBar 挡住 */
@Immutable
internal data class MainInsets(val top: Float, val bottom: Float)

/** 爱车页顶部那一行（爱车 / 购车、返回栏）的高度，不含状态栏 */
internal val HeaderHeight = 52.dp

/** 主页底部助手圆钮的位置，新功能引导用；不在主页里是 null */
internal val LocalAssistantAnchor = staticCompositionLocalOf<OverlayAnchor?> { null }
