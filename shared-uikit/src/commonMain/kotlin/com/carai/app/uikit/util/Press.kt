package com.carai.app.uikit.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.util.Throttler
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.semantics.Role

/**
 * 带按压反馈的点击：按下轻微缩小、松开弹回，不显示默认的灰色矩形。防连点规则与 [throttleClick] 相同。
 * 放在背景 / 裁剪之前，整个控件才会一起缩放：`Modifier.pressable { … }.clip(shape).background(color)`
 * @param throttleMs 0 = 不防连点（标签、开关等可以快速切换的控件）
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    scale: Float = 0.97f,
    throttleMs: Long = 600,
    interactionSource: MutableInteractionSource? = null,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) scale else 1f, tween(AppMotion.FAST))
    val throttler = remember(throttleMs) { Throttler(throttleMs) { nowMillis() } }
    graphicsLayer { scaleX = s; scaleY = s }
        .a11yClickable(enabled, role, source) { if (throttleMs <= 0 || throttler.tryAcquire()) onClick() }
}

/** 没有任何视觉反馈的点击：控件自己已经有状态动画，或只是为了扩大点击区域 */
fun Modifier.plainClick(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    a11yClickable(enabled, role, remember { MutableInteractionSource() }, onClick)
}
