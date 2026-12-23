package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.components.overlay.rememberPresence
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.DarkPalette
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Loading 卡片当前显示的内容：[type] 为 LOADING，或收尾的 SUCCESS / ERROR */
internal data class LoadingSpec(val text: String, val type: ToastType = ToastType.LOADING)

/**
 * 立即拦截操作，但卡片晚 [SHOW_DELAY] 才出现：很快结束的请求不会闪一下；
 * 出现后至少停留 [MIN_VISIBLE]，不会刚出来就消失。
 */
@Composable
internal fun LoadingLayer(spec: LoadingSpec?, onResultTimeout: () -> Unit) {
    var card by remember { mutableStateOf<LoadingSpec?>(null) }
    var visible by remember { mutableStateOf(false) }
    val presence = rememberPresence(visible) { card = null }
    val clock = remember { ShownAt() }

    LaunchedEffect(spec) {
        when {
            spec == null -> if (visible) {
                val shownFor = withFrameMillis { it } - clock.millis
                if (card?.type == ToastType.LOADING) delay((MIN_VISIBLE - shownFor).coerceAtLeast(0))
                visible = false
            }
            else -> {
                if (!visible) {
                    if (spec.type == ToastType.LOADING) delay(SHOW_DELAY)
                    clock.millis = withFrameMillis { it }
                }
                card = spec
                visible = true
                if (spec.type != ToastType.LOADING) {
                    delay(RESULT_VISIBLE)
                    onResultTimeout()
                }
            }
        }
    }

    if (spec?.type == ToastType.LOADING) Box(Modifier.fillMaxSize().blockTouches())
    val content = card ?: return
    if (!presence.present) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = presence.value * SCRIM_ALPHA }.background(AppColors.mask))
        Column(
            Modifier.graphicsLayer {
                alpha = presence.value
                scaleX = 0.88f + 0.12f * presence.value
                scaleY = scaleX
            }.widthIn(min = 124.dp, max = 220.dp).heightIn(min = 116.dp).clip(RoundedCornerShape(AppDimens.radiusCard))
                .background(AppColors.inverseBg).padding(horizontal = AppDimens.space5, vertical = AppDimens.space5),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimens.space3, Alignment.CenterVertically),
        ) {
            if (content.type == ToastType.LOADING) AppSpinner(size = 36.dp, modifier = Modifier.padding(2.dp), color = DarkPalette.textPrimary)
            else StatusIcon(content.type, 40.dp)
            if (content.text.isNotEmpty()) Text(
                content.text, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.4f, color = DarkPalette.textPrimary, textAlign = TextAlign.Center),
            )
        }
    }
}

private class ShownAt { var millis = 0L }

private const val SHOW_DELAY = 200L
private const val MIN_VISIBLE = 500L
private const val RESULT_VISIBLE = 1200L
private const val SCRIM_ALPHA = 0.4f
