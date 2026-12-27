package com.carai.app.uikit.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.Throttler
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11yClickable
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.interaction.collectIsPressedAsState
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.semantics.Role

private fun nowMillis(): Long = if (Kit.isInstalled) Kit.core.clock.nowMillis() else 0L

/** 整行可点：按下时变底色（松手淡出），并防连点。[base] 是平时的底色：Kuikly 一个节点只有一层背景，不能在外面再叠 background */
internal fun Modifier.pressableRow(enabled: Boolean = true, base: Color = Color.Transparent, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val down = AppColors.subtleBg
    val bg by animateColorAsState(if (pressed) down else if (base.alpha == 0f) down.copy(alpha = 0f) else base, tween(AppMotion.FAST))
    val throttler = remember { Throttler(600) { nowMillis() } }
    background(bg).a11yClickable(enabled, Role.Button, source) { if (throttler.tryAcquire()) onClick() }
}
