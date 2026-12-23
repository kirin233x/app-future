package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.platform.LocalConfiguration
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntRect
import com.tencent.kuikly.compose.ui.unit.IntSize
import com.tencent.kuikly.compose.ui.unit.dp

/** 锚定在组件旁的浮层（菜单、气泡共用）：从锚点方向缩放淡入，自动选上下方向、不出屏 */
@Composable
internal fun AnchoredPopup(
    visible: Boolean,
    anchor: OverlayAnchor,
    onDismiss: () -> Unit,
    color: Color,
    side: PopupSide,
    align: PopupAlign,
    arrow: Boolean,
    radius: Dp = AppDimens.radiusBlock,
    onHidden: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    OverlayLayer(visible, onDismiss, enterMillis = AppMotion.NORMAL, exitMillis = AppMotion.FAST, scrim = Color.Transparent, onHidden = onHidden) { presence ->
        val config = LocalConfiguration.current
        // 打开后锚点即使移动（列表惯性滚动）也不跟着跳
        val bounds = remember { anchor.bounds() ?: IntRect(0, 0, 0, 0) }
        var placement by remember { mutableStateOf<PopupPlacement?>(null) }
        val arrowHeight = if (arrow) ARROW_HEIGHT else 0.dp
        val shape = RoundedCornerShape(radius)
        Layout(
            content = {
                Box(
                    Modifier.graphicsLayer {
                        val p = presence.value
                        val at = placement
                        val scale = 0.8f + 0.2f * p
                        alpha = p
                        scaleX = scale
                        scaleY = scale
                        // Kuikly 的缩放只认中心点，用位移补偿出「从箭头处长出来」的效果
                        if (at != null) {
                            val shadow = SHADOW_SPACE.toPx()
                            translationX = (1f - scale) * (at.arrowX + shadow - size.width / 2)
                            translationY = (1f - scale) * (size.height / 2 - shadow) * (if (at.above) 1 else -1)
                        }
                    },
                ) {
                    // padding 要放在单独一层：同一节点上的 padding 不会撑大原生视图
                    Box(Modifier.padding(SHADOW_SPACE)) {
                        Box(Modifier.padding(vertical = arrowHeight).shadow(ELEVATION, shape).clip(shape).background(color).blockTouches()) { content() }
                        if (arrow) Canvas(Modifier.matchParentSize()) {
                            val at = placement ?: return@Canvas
                            val w = ARROW_WIDTH.toPx() / 2
                            val h = ARROW_HEIGHT.toPx()
                            val x = at.arrowX.toFloat()
                            // 尖角朝向锚点；与气泡重叠 1px，避免接缝
                            val base = if (at.above) size.height - h - 1f else h + 1f
                            val tip = if (at.above) size.height else 0f
                            val shoulder = if (at.above) tip - h * 0.25f else tip + h * 0.25f
                            val path = Path().apply {
                                moveTo(x - w, base)
                                lineTo(x - w * 0.22f, shoulder)
                                quadraticBezierTo(x, tip, x + w * 0.22f, shoulder)
                                lineTo(x + w, base)
                                close()
                            }
                            drawPath(path, color)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val edge = AppDimens.space3.roundToPx()
            val top = maxOf(config.safeAreaInsets.top, config.statusBarHeight).dp.roundToPx() + AppDimens.space1.roundToPx()
            val bottom = constraints.maxHeight - config.safeAreaInsets.bottom.dp.roundToPx() - AppDimens.space1.roundToPx()
            val space = SHADOW_SPACE.roundToPx()
            val child = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth - edge * 2 + space * 2, maxHeight = bottom - top + space * 2))
            val gap = (if (arrow) 2.dp else AppDimens.space1).roundToPx()
            val at = placePopup(
                bounds, IntSize(child.width - space * 2, child.height - space * 2), constraints.maxWidth, top, bottom, gap, edge,
                arrowInset = (radius + ARROW_WIDTH / 2).roundToPx(), side = side, align = align,
            )
            placement = at
            layout(constraints.maxWidth, constraints.maxHeight) { child.place(at.x - space, at.y - space) }
        }
    }
}

private val ARROW_WIDTH = 16.dp
private val ARROW_HEIGHT = 8.dp
private val ELEVATION = 16.dp

/** 半透明时图层会按边界裁剪，四周留出空间阴影才不会被切成直角 */
private val SHADOW_SPACE = 24.dp
