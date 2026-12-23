package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.overlay.rememberPresence
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.theme.DarkPalette
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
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
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Toast 样式：[TEXT] 无图标；[LOADING] 不挡操作的加载提示，不会自动消失 */
enum class ToastType { TEXT, SUCCESS, ERROR, WARNING, INFO, LOADING }

/** 默认 [CENTER]：不会被键盘、底部面板、TabBar 挡住 */
enum class ToastPosition { TOP, CENTER, BOTTOM }

/** 每次调用都是新实例：相同文字再弹一次会重新计时 */
internal class ToastSpec(val text: String, val type: ToastType, val position: ToastPosition, val durationMillis: Long)

private const val TOAST_MIN_MILLIS = 2000L
private const val TOAST_MAX_MILLIS = 4500L

/** 字越多停留越久，保证能读完 */
internal fun toastDuration(text: String): Long = (1200L + text.length * 90L).coerceIn(TOAST_MIN_MILLIS, TOAST_MAX_MILLIS)

/** [spec] 为 null 时退场。连续弹出时外壳留在原位，只淡出淡入文字 */
@Composable
internal fun ToastLayer(spec: ToastSpec?, topInset: Float, bottomInset: Float, onTimeout: (ToastSpec) -> Unit) {
    var shown by remember { mutableStateOf<ToastSpec?>(null) }
    val presence = rememberPresence(spec != null) { shown = null }
    val swap = remember { Animatable(1f) }
    LaunchedEffect(spec) {
        if (spec == null) return@LaunchedEffect
        val replacing = shown?.let { it.text != spec.text || it.type != spec.type } == true
        if (replacing) swap.animateTo(0f, tween(SWAP_OUT_MILLIS))
        shown = spec
        swap.animateTo(1f, tween(AppMotion.FAST))
    }
    LaunchedEffect(spec) {
        if (spec == null || spec.type == ToastType.LOADING) return@LaunchedEffect
        delay(spec.durationMillis)
        onTimeout(spec)
    }
    val toast = shown ?: return
    if (!presence.present) return
    val align = when (toast.position) {
        ToastPosition.TOP -> Alignment.TopCenter
        ToastPosition.CENTER -> Alignment.Center
        ToastPosition.BOTTOM -> Alignment.BottomCenter
    }
    Box(Modifier.fillMaxSize().padding(top = topInset.dp + AppDimens.topBarHeight + AppDimens.space2, bottom = bottomInset.dp + 96.dp), contentAlignment = align) {
        Box(
            Modifier.padding(horizontal = 40.dp).graphicsLayer {
                val p = presence.value
                alpha = p
                scaleX = 0.92f + 0.08f * p
                scaleY = scaleX
                translationY = (1f - p) * 12.dp.toPx() * if (toast.position == ToastPosition.TOP) -1 else 1
            }.widthIn(min = 72.dp, max = 312.dp).heightIn(min = AppDimens.touchTarget).clip(RoundedCornerShape(TOAST_RADIUS))
                .background(AppColors.inverseBg).padding(horizontal = AppDimens.space5, vertical = AppDimens.space3),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.graphicsLayer { alpha = swap.value },
                horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToastIcon(toast.type)
                Text(
                    toast.text,
                    Modifier.weight(1f, fill = false),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontSize = AppFonts.body, lineHeight = AppFonts.body * 1.4f, color = DarkPalette.textPrimary,
                        textAlign = if (toast.type == ToastType.TEXT) TextAlign.Center else TextAlign.Start,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ToastIcon(type: ToastType) {
    when (type) {
        ToastType.TEXT -> Unit
        ToastType.LOADING -> AppSpinner(size = AppDimens.iconM, color = DarkPalette.textPrimary)
        else -> StatusIcon(type)
    }
}

/** 深色底上的状态图标（Toast / Loading 收尾 / 通知共用） */
@Composable
internal fun StatusIcon(type: ToastType, size: Dp = AppDimens.iconM) {
    val (icon, tint) = when (type) {
        ToastType.SUCCESS -> AppIcons.SUCCESS to DarkPalette.success
        ToastType.ERROR -> AppIcons.ERROR to DarkPalette.danger
        ToastType.WARNING -> AppIcons.WARNING to DarkPalette.warning
        else -> AppIcons.INFO to DarkPalette.brand
    }
    AppIcon(icon, size = size, tint = tint, filled = true)
}

private const val SWAP_OUT_MILLIS = 80
private val TOAST_RADIUS = 22.dp
