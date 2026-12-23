package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.components.overlay.rememberPresence
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.theme.DarkPalette
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectVerticalDragGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.carai.app.uikit.window.FloatingMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal class SnackbarSpec(
    val message: String, val actionText: String?, val icon: IconData?, val durationMillis: Long,
    val bottomOffset: Dp, val onResult: (Boolean) -> Unit,
)

/** 底部提示条：带一个操作（撤销、去查看），到时自动消失，不挡页面操作 */
@Composable
internal fun SnackbarLayer(spec: SnackbarSpec?, bottomInset: Float, onDone: (SnackbarSpec, Boolean) -> Unit) {
    var shown by remember { mutableStateOf<SnackbarSpec?>(null) }
    if (spec != null) shown = spec
    val presence = rememberPresence(spec != null) { shown = null }
    LaunchedEffect(spec) {
        if (spec == null) return@LaunchedEffect
        delay(spec.durationMillis)
        onDone(spec, false)
    }
    val bar = shown ?: return
    if (!presence.present) return
    Box(Modifier.fillMaxSize().padding(bottom = bottomInset.dp + bar.bottomOffset + AppDimens.space4), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.padding(horizontal = AppDimens.pagePadding).graphicsLayer {
                alpha = presence.value
                translationY = (1f - presence.value) * 56.dp.toPx()
            }.widthIn(max = FloatingMaxWidth).fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.inverseBg)
                .blockTouches().padding(start = AppDimens.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (bar.icon != null) AppIcon(bar.icon, Modifier.padding(end = AppDimens.space2), tint = DarkPalette.textPrimary)
            Text(
                bar.message, Modifier.weight(1f).padding(vertical = AppDimens.space3), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = AppFonts.body, lineHeight = AppFonts.body * 1.4f, color = DarkPalette.textPrimary),
            )
            if (bar.actionText != null) Box(
                Modifier.height(48.dp).throttleClick { if (bar === spec) onDone(bar, true) }.padding(horizontal = AppDimens.space4),
                contentAlignment = Alignment.Center,
            ) {
                Text(bar.actionText, style = TextStyle(fontSize = AppFonts.body, color = DarkPalette.brand, fontWeight = FontWeight.Medium))
            } else Box(Modifier.size(AppDimens.space4))
        }
    }
}

internal class NoticeSpec(val title: String, val message: String, val icon: IconData, val durationMillis: Long, val onClick: (() -> Unit)?)

/** 顶部通知横幅：从状态栏下滑入，上滑可收起 */
@Composable
internal fun NoticeLayer(spec: NoticeSpec?, topInset: Float, onDone: (NoticeSpec) -> Unit) {
    var shown by remember { mutableStateOf<NoticeSpec?>(null) }
    if (spec != null) shown = spec
    val presence = rememberPresence(spec != null, enterMillis = AppMotion.SLOW, exitMillis = AppMotion.NORMAL) { shown = null }
    LaunchedEffect(spec) {
        if (spec == null) return@LaunchedEffect
        delay(spec.durationMillis)
        onDone(spec)
    }
    val notice = shown ?: return
    if (!presence.present) return
    val shape = RoundedCornerShape(AppDimens.radiusCard)
    Box(Modifier.fillMaxSize().padding(top = topInset.dp + AppDimens.space2), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.padding(horizontal = AppDimens.space3).graphicsLayer {
                translationY = (presence.value - 1f) * (topInset + 96f).dp.toPx()
            }.widthIn(max = FloatingMaxWidth).fillMaxWidth().shadow(12.dp, shape).clip(shape).background(AppColors.floatBg)
                .blockTouches { if (notice === spec) { notice.onClick?.invoke(); onDone(notice) } }
                .pointerInput(spec) { detectVerticalDragGestures { _, dy -> if (dy < -4f && spec != null) onDone(spec) } }
                .padding(AppDimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space3),
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.brandSoft), contentAlignment = Alignment.Center) {
                AppIcon(notice.icon, tint = AppColors.brand, filled = true)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(notice.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, fontWeight = FontWeight.Medium))
                if (notice.message.isNotEmpty()) Text(notice.message, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
            }
        }
    }
}
