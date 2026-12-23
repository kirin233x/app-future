package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.components.overlay.OverlayLayer
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer

/** 全屏模态的转场：[SLIDE] 从底部升起（表单、筛选）；[FADE] 淡入放大（看图、引导） */
enum class CoverTransition { SLIDE, FADE }

/**
 * 全屏模态：盖住整个页面（含导航栏和 TabBar），返回键关闭。内容自己处理顶部安全区，例如放一个 AppTopBar。
 * 只属于当前页面的临时流程用它；有独立地址、要能回跳的用路由打开新页面。
 * ```
 * ContentCover(show, onDismiss = { show = false }) { Column { AppTopBar("编辑", topInset, showBack = false) { SheetTextButton("关闭") { show = false } }; … } }
 * ```
 */
@Composable
fun ContentCover(
    visible: Boolean,
    onDismiss: () -> Unit,
    transition: CoverTransition = CoverTransition.SLIDE,
    containerColor: Color = AppColors.pageBg,
    dismissOnBack: Boolean = true,
    onHidden: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val slide = transition == CoverTransition.SLIDE
    OverlayLayer(
        visible, onDismiss, dismissOnBack = dismissOnBack, onHidden = onHidden, dismissOnOutside = false,
        enterMillis = if (slide) AppMotion.SLOW else AppMotion.NORMAL, exitMillis = if (slide) AppMotion.NORMAL else AppMotion.FAST,
    ) { presence ->
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = presence.value
                if (slide) translationY = (1f - p) * size.height else alpha = p
            }.background(containerColor).blockTouches(),
        ) {
            // 只放大内容，底色铺满不动，否则会露出四边
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    if (!slide) {
                        scaleX = 0.92f + 0.08f * presence.value
                        scaleY = scaleX
                    }
                },
                content = content,
            )
        }
    }
}
