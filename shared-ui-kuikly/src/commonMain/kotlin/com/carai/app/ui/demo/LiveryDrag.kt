package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppImage
import com.tencent.kuikly.compose.foundation.gestures.detectVerticalDragGestures
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Rect
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.boundsInRoot
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.compose.ui.layout.positionInRoot
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/** 把图片从底部拖到车身上：横着滑还是滚动列表，竖着拖才拿起图片 */
@Stable
internal class LiveryDrag {
    /** 从相册选过的照片，本地路径 */
    val photos = mutableStateListOf<String>()
    private var image by mutableStateOf<String?>(null)
    private var at by mutableStateOf(Offset.Zero)
    private var origin = Offset.Zero
    private var target = Rect.Zero

    /** 页面最外层，拖着的图片相对它定位 */
    fun root(): Modifier = Modifier.onGloballyPositioned { origin = it.positionInRoot() }

    /** 可以放下图片的画面 */
    fun stage(): Modifier = Modifier.onGloballyPositioned { target = it.boundsInRoot() }

    /** 可以拿起的图片；[onDrop] 给出松手处在画面里的位置（dp），没拖到画面里不调用 */
    fun source(image: String, onDrop: (x: Float, y: Float) -> Unit): Modifier = Modifier.composed {
        val drop by rememberUpdatedState(onDrop)
        val corner = arrayOf(Offset.Zero)
        val density = LocalDensity.current.density
        onGloballyPositioned { corner[0] = it.positionInRoot() }.pointerInput(image) {
            var from = Offset.Zero
            detectVerticalDragGestures(
                onDragStart = { from = corner[0]; at = from + it; this@LiveryDrag.image = image },
                onDragEnd = {
                    this@LiveryDrag.image = null
                    if (target.contains(at)) drop((at.x - target.left) / density, (at.y - target.top) / density)
                },
                onDragCancel = { this@LiveryDrag.image = null },
            ) { change, _ ->
                change.consume()
                at = from + change.position
            }
        }
    }

    /** 跟着手指的图片，放在页面最上层 */
    @Composable
    fun Ghost() {
        val shown = image ?: return
        AppImage(
            shown,
            Modifier.offset { val half = 40.dp.toPx(); IntOffset((at.x - origin.x - half).roundToInt(), (at.y - origin.y - half).roundToInt()) }.size(80.dp).alpha(0.85f),
            placeholder = Color.Transparent,
            fadeIn = false,
        )
    }
}
