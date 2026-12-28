package com.carai.app.ui.common

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.components.overlay.OverlayAnchor

/** 主页 Tab 内容的安全区。内容铺到屏幕底部，列表用 [bottom] 做底部内边距，最后一项不会被悬浮 TabBar 挡住 */
@Immutable
internal data class MainInsets(val top: Float, val bottom: Float)

/** 主页底部助手圆钮的位置，新功能引导用；不在主页里是 null */
internal val LocalAssistantAnchor = staticCompositionLocalOf<OverlayAnchor?> { null }
