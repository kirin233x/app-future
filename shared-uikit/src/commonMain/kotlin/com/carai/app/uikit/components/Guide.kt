package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.i18n.i18n
import com.carai.app.core.overlay.PromptPriority
import com.carai.app.core.overlay.PromptRule
import com.carai.app.uikit.components.overlay.AnchoredPopup
import com.carai.app.uikit.components.overlay.LocalOverlayStack
import com.carai.app.uikit.components.overlay.OverlayAnchor
import com.carai.app.uikit.components.overlay.OverlayLayer
import com.carai.app.uikit.components.overlay.PopupAlign
import com.carai.app.uikit.components.overlay.PopupSide
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.focusWhenOpened
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntRect
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** 引导的一步：[anchor] 用 `Modifier.overlayAnchor` 挂在要介绍的组件上，组件不在屏幕里时跳过这一步 */
class GuideStep(val anchor: OverlayAnchor, val title: String, val text: String)

/**
 * 新功能引导：周围变暗、逐个介绍组件。同一个账号的同一个 [version] 只出现一次，一次启动最多出现一个引导；
 * 和其他弹窗排队（[PromptPriority.NOTICE]），页面看不见、目标组件都不在时不出现，也不算看过。
 * ```
 * val anchor = rememberOverlayAnchor()
 * AppIconButton(..., modifier = Modifier.overlayAnchor(anchor))
 * AppGuide("car.home", ready = status != null, steps = listOf(GuideStep(anchor, "助手", "可以直接说话控车")))
 * ```
 * @param ready 页面内容出来了，组件位置不会再变
 */
@Composable
fun AppGuide(id: String, ready: Boolean, steps: List<GuideStep>, version: Int = 1) {
    val overlay = LocalOverlay.current
    val latest by rememberUpdatedState(steps)
    val density = LocalDensity.current
    val window by rememberUpdatedState(LocalWindowInfo.current)
    val stack = LocalOverlayStack.current
    val active by LocalTabActive.current
    LaunchedEffect(id, version, ready, active) {
        val seen = Kit.core.seen
        if (!ready || !active || !seen.canGuide(id, version)) return@LaunchedEffect
        // 等入场动画结束、开屏和别的弹窗关掉，锚点停稳
        delay(SETTLE_MS)
        snapshotFlow { stack.entries.isEmpty() }.first { it }
        overlay.guide(
            latest,
            PromptRule(
                PromptPriority.NOTICE, key = "guide",
                valid = { seen.canGuide(id, version) && latest.any { it.anchor.isOnScreen(with(density) { window.widthDp.dp.roundToPx() }, with(density) { window.heightDp.dp.roundToPx() }) } },
                onShown = { seen.guideShown(id, version) },
            ),
        )
    }
}

/** 直接播放一遍，不看记录（「帮助」里重看）。看完返回 true，中途跳过返回 false */
suspend fun OverlayController.guide(steps: List<GuideStep>, rule: PromptRule = PromptRule()): Boolean =
    requests.await(false, rule) { r, visible, onHidden -> GuideOverlay(visible, steps, r::answer, onHidden) }

private fun OverlayAnchor.isOnScreen(width: Int, height: Int): Boolean =
    bounds()?.let { it.width > 0 && it.height > 0 && it.left >= 0 && it.top >= 0 && it.right <= width && it.bottom <= height } == true

@Composable
private fun GuideOverlay(visible: Boolean, steps: List<GuideStep>, onResult: (Boolean) -> Unit, onHidden: () -> Unit) {
    OverlayLayer(visible, { onResult(false) }, scrim = Color.Transparent, dismissOnOutside = false, onHidden = onHidden) { presence ->
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = presence.value }) {
            val density = LocalDensity.current
            val width = with(density) { maxWidth.roundToPx() }
            val height = with(density) { maxHeight.roundToPx() }
            // 折叠、旋转后组件换了位置，重新找
            key(width, height) {
                val present = remember { steps.filter { it.anchor.isOnScreen(width, height) } }
                var index by remember { mutableStateOf(0) }
                val step = present.getOrNull(index)
                if (step == null) LaunchedEffect(Unit) { onResult(false) }
                else key(index) {
                    Spotlight(remember { step.anchor.bounds()!! }, maxWidth, maxHeight)
                    val next = { if (index == present.lastIndex) onResult(true) else index++ }
                    AnchoredPopup(visible, step.anchor, { next() }, AppColors.floatBg, PopupSide.BOTTOM, PopupAlign.CENTER, arrow = true) {
                        GuideBubble(step, index, present.size, onSkip = { onResult(false) }, onNext = { next() })
                    }
                }
            }
        }
    }
}

/** 目标四周压暗，中间留空 */
@Composable
private fun Spotlight(target: IntRect, width: Dp, height: Dp) {
    val color = AppColors.mask
    with(LocalDensity.current) {
        val left = (target.left.toDp() - GAP).coerceAtLeast(0.dp)
        val top = (target.top.toDp() - GAP).coerceAtLeast(0.dp)
        val right = (target.right.toDp() + GAP).coerceAtMost(width)
        val bottom = (target.bottom.toDp() + GAP).coerceAtMost(height)
        Box(Modifier.size(width, top).background(color))
        Box(Modifier.offset(y = bottom).size(width, height - bottom).background(color))
        Box(Modifier.offset(y = top).size(left, bottom - top).background(color))
        Box(Modifier.offset(right, top).size(width - right, bottom - top).background(color))
        Box(Modifier.offset(left, top).size(right - left, bottom - top).border(2.dp, Color.White))
    }
}

@Composable
private fun GuideBubble(step: GuideStep, index: Int, total: Int, onSkip: () -> Unit, onNext: () -> Unit) {
    Column(Modifier.widthIn(max = 280.dp).padding(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        Text(step.title, Modifier.focusWhenOpened(), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        Text(step.text, style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.5f, color = AppColors.textSecondary))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (total > 1) "${index + 1}/$total" else "", Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textHint))
            if (index < total - 1) GuideAction(i18n("ui_skip"), AppColors.textSecondary, onSkip)
            GuideAction(if (index < total - 1) i18n("ui_next") else i18n("common_got_it"), AppColors.brand, onNext)
        }
    }
}

@Composable
private fun GuideAction(text: String, color: Color, onClick: () -> Unit) =
    Text(text, Modifier.throttleClick(onClick = onClick).padding(horizontal = AppDimens.space3, vertical = AppDimens.space2), style = TextStyle(fontSize = AppFonts.body, color = color, fontWeight = FontWeight.Medium))

private val GAP = 4.dp
private const val SETTLE_MS = 600L
