package com.carai.app.uikit.motion

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.components.LoadingSpinner
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 长按确认按钮：按住 [holdMs] 毫秒，底色铺满后触发，中途松手取消。用于解锁、开后备箱、一键启动这类误触代价大的操作，
 * 代替「点一下再弹窗确认」。
 * ```
 * HoldButton("长按解锁", icon = AppIcons.UNLOCK) { control(UNLOCK) }
 * ```
 */
@Composable
fun HoldButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: IconData? = null,
    holdMs: Int = 900,
    enabled: Boolean = true,
    loading: Boolean = false,
    color: Color = AppColors.brand,
    onConfirmed: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val holding = pressed
    val scope = rememberCoroutineScope()
    val confirmed by rememberUpdatedState(onConfirmed)
    val active = enabled && !loading
    val tint = if (enabled) color else AppColors.disabled
    Box(
        modifier.fillMaxWidth().height(AppDimens.buttonHeight + 6.dp)
            .then(rememberNativeMotion(holding, MotionCurve.Quick)).graphicsLayer { val s = if (holding) 0.98f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(26.dp)).background(tint.copy(alpha = 0.14f))
            .a11y(text, role = Role.Button).pointerInput(active, holdMs) {
                if (!active) return@pointerInput
                detectTapGestures(onPress = {
                    pressed = true
                    Kit.core.system.vibrate(HapticType.LIGHT)
                    val job = scope.launch {
                        delay(holdMs.toLong())
                        Kit.core.system.vibrate(HapticType.SUCCESS)
                        pressed = false
                        confirmed()
                    }
                    tryAwaitRelease()
                    job.cancel()
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().then(rememberNativeMotion(holding, if (holding) MotionCurve.Linear.withDuration(holdMs) else MotionCurve.Smooth))
                .graphicsLayer { translationX = if (holding) 0f else -size.width }.background(tint.copy(alpha = 0.32f)),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            if (loading) LoadingSpinner(size = AppDimens.iconM, color = tint) else if (icon != null) AppIcon(icon, size = AppDimens.iconM, tint = tint)
            Text(text, style = TextStyle(fontSize = AppFonts.subtitle, color = tint, fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
    }
}
