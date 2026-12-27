package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.core.overlay.PromptPriority
import com.carai.app.core.overlay.PromptRule
import com.carai.app.uikit.components.overlay.OverlayLayer
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 活动弹窗：一张竖图（宽高比 3:4），下面一个关闭按钮。点图片返回 true，关闭返回 false。
 * 和确认框排在同一个队列里，不会叠在一起；优先级最低，别的弹窗来了就让位（返回 false）。
 * [valid] 轮到它时再问一次还要不要弹；[onShown] 真正显示出来时调用。
 * ```
 * if (overlay.imagePopup(imageUrl)) openLink(link)
 * ```
 */
suspend fun OverlayController.imagePopup(imageUrl: String, isAd: Boolean = false, contentDescription: String? = null, valid: () -> Boolean = { true }, onShown: () -> Unit = {}): Boolean =
    requests.await(false, PromptRule(PromptPriority.PROMOTION, valid = valid, onShown = onShown)) { r, visible, onHidden -> ImagePopup(visible, imageUrl, isAd, contentDescription, r::answer, onHidden) }

@Composable
private fun ImagePopup(visible: Boolean, imageUrl: String, isAd: Boolean, contentDescription: String?, onResult: (Boolean) -> Unit, onHidden: () -> Unit) {
    // 点遮罩不关：图片外的空白容易误触
    OverlayLayer(visible, { onResult(false) }, dismissOnOutside = false, onHidden = onHidden) { presence ->
        Column(
            Modifier.align(Alignment.Center).graphicsLayer {
                alpha = presence.value
                scaleX = 0.88f + 0.12f * presence.value
                scaleY = scaleX
            }.padding(horizontal = 44.dp).widthIn(max = 320.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space5),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
                AppImage(
                    imageUrl, Modifier.fillMaxSize().throttleClick { onResult(true) },
                    shape = RoundedCornerShape(AppDimens.radiusSheet), contentDescription = contentDescription,
                )
                if (isAd) Text(i18n("ui_ad"), Modifier.align(Alignment.BottomEnd).padding(AppDimens.space3), style = TextStyle(fontSize = AppFonts.caption, color = Color.White.copy(alpha = 0.8f)))
            }
            Box(Modifier.size(40.dp).border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape).throttleClick { onResult(false) }, contentAlignment = Alignment.Center) {
                AppIcon(AppIcons.CLOSE, size = 18.dp, tint = Color.White)
            }
        }
    }
}
