package com.carai.app.ui.common

import androidx.compose.runtime.Immutable

/** 主页 Tab 内容的安全区。内容铺到屏幕底部，列表用 [bottom] 做底部内边距，最后一项不会被悬浮 TabBar 挡住 */
@Immutable
internal data class MainInsets(val top: Float, val bottom: Float)
