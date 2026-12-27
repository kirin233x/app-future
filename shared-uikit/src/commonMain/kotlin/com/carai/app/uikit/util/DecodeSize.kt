package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.manager.PagerManager

/**
 * 告诉原生图片按多大解码，协议见 docs/modules/components.md「图片解码」。加在 Image 上。
 * 图片地址在绘制时才交给原生，所以布局时写下去正好赶在加载之前；之后控件变大不会重新加载。
 */
@Composable
internal fun rememberDecodeSize(zoom: Int): Modifier = remember(zoom) { DecodeSize(zoom).modifier }

private class DecodeSize(private val zoom: Int) {
    private var view: DeclarativeBaseView<*, *>? = null
    private var sent = false

    val modifier = Modifier.nativeRef { view = this }.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        send(placeable.width, placeable.height)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    private fun send(width: Int, height: Int) {
        val attr = view?.getViewAttr() ?: return
        if (sent) return
        sent = true
        // 高度由图片撑开的，这时还不知道大小：不传，原生按自己的上限解码
        val sized = width > 0 && height > 0
        if (PagerManager.getCurrentPager().pageData.isOhOs) {
            // 系统按控件大小解码；要放大看的图保持原样
            if (sized && zoom == 1) attr.setProp("decodeToView", "1")
        } else {
            attr.setProp("imageParams", if (sized) """{"width":$width,"height":$height,"zoom":$zoom}""" else """{"zoom":$zoom}""")
        }
    }
}
