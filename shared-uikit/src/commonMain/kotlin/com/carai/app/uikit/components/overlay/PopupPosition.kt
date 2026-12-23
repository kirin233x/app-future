package com.carai.app.uikit.components.overlay

import androidx.compose.runtime.Stable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.LayoutCoordinates
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.compose.ui.layout.positionInRoot
import com.tencent.kuikly.compose.ui.unit.IntRect
import com.tencent.kuikly.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** 气泡、菜单的锚点：[rememberOverlayAnchor] 创建，[overlayAnchor] 挂到触发它的组件上 */
@Stable
class OverlayAnchor internal constructor() {
    internal var coordinates: LayoutCoordinates? = null

    /** 打开时现取位置，列表滚动过也准确 */
    internal fun bounds(): IntRect? {
        val c = coordinates?.takeIf { it.isAttached } ?: return null
        val p = c.positionInRoot()
        val x = p.x.roundToInt()
        val y = p.y.roundToInt()
        return IntRect(x, y, x + c.size.width, y + c.size.height)
    }
}

@Composable
fun rememberOverlayAnchor(): OverlayAnchor = remember { OverlayAnchor() }

fun Modifier.overlayAnchor(anchor: OverlayAnchor): Modifier = onGloballyPositioned { anchor.coordinates = it }

/** 气泡相对锚点的首选位置；那一侧放不下时自动换到另一侧 */
enum class PopupSide { TOP, BOTTOM }

/** 水平对齐：[AUTO] 锚点在屏幕右半边时右边缘对齐，否则左边缘对齐（菜单）；[CENTER] 与锚点中心对齐（气泡） */
internal enum class PopupAlign { AUTO, CENTER }

/** @param above 浮层在锚点上方；@param arrowX 箭头中心相对浮层左边缘 */
internal data class PopupPlacement(val x: Int, val y: Int, val above: Boolean, val arrowX: Int)

/**
 * 计算浮层位置（像素）：不出屏、不压住锚点；上下都放不下时选空间大的一侧并贴边。
 * @param edge 与屏幕左右的最小间距；[top] / [bottom] 是上下安全线
 */
internal fun placePopup(
    anchor: IntRect, popup: IntSize, width: Int, top: Int, bottom: Int, gap: Int, edge: Int, arrowInset: Int, side: PopupSide, align: PopupAlign,
): PopupPlacement {
    val roomAbove = anchor.top - gap - top
    val roomBelow = bottom - anchor.bottom - gap
    val above = when {
        side == PopupSide.TOP && popup.height <= roomAbove -> true
        side == PopupSide.BOTTOM && popup.height <= roomBelow -> false
        else -> roomAbove > roomBelow
    }
    val y = if (above) anchor.top - gap - popup.height else anchor.bottom + gap
    val center = (anchor.left + anchor.right) / 2
    val x = when {
        align == PopupAlign.CENTER -> center - popup.width / 2
        center > width / 2 -> anchor.right - popup.width
        else -> anchor.left
    }.coerceIn(edge, (width - edge - popup.width).coerceAtLeast(edge))
    val arrowMax = (popup.width - arrowInset).coerceAtLeast(arrowInset)
    return PopupPlacement(
        x, y.coerceIn(top, (bottom - popup.height).coerceAtLeast(top)), above, (center - x).coerceIn(arrowInset, arrowMax),
    )
}
