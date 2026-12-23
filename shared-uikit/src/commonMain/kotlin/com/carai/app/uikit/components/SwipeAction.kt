package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animate
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.gestures.Orientation
import com.tencent.kuikly.compose.foundation.gestures.draggable
import com.tencent.kuikly.compose.foundation.gestures.rememberDraggableState
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.layoutId
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** 左滑露出的一个操作 */
@Immutable
data class SwipeActionItem(val text: String, val color: Color, val icon: IconData? = null, val onClick: () -> Unit)

/** 一组滑动项共用：打开一个时自动收起另一个。用 [rememberSwipeActionGroup] 创建 */
@Stable
class SwipeActionGroup internal constructor() {
    internal var openKey by mutableStateOf<Any?>(null)

    /** 收起当前打开的项（列表滚动、刷新时调用） */
    fun close() { openKey = null }
}

@Composable
fun rememberSwipeActionGroup(): SwipeActionGroup = remember { SwipeActionGroup() }

private val ActionWidth = 72.dp

/**
 * 左滑操作（删除、置顶）。只响应横向拖动，不影响列表上下滚动；点击任一操作后自动收起。
 * @param key 组内唯一标识，一般用数据 id
 * @param dividerIndent 在 [CellGroup] 里分割线的起点，行内有图标时传「图标右侧文字的起点」
 * @param background 内容底色，必须不透明，否则会透出下面的按钮
 * ```
 * val group = rememberSwipeActionGroup()
 * SwipeAction(item.id, group, listOf(SwipeActionItem("删除", AppColors.danger) { remove(item) })) { ListItem(item.name) }
 * ```
 */
@Composable
fun SwipeAction(
    key: Any,
    group: SwipeActionGroup,
    actions: List<SwipeActionItem>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    background: Color = AppColors.cardBg,
    dividerIndent: Dp = CellPadding,
    content: @Composable () -> Unit,
) {
    val limit = with(LocalDensity.current) { ActionWidth.toPx() } * actions.size
    var offset by remember(key) { mutableFloatStateOf(0f) }
    var dragging by remember(key) { mutableStateOf(false) }
    val open = group.openKey == key
    // 松手、被其他项挤掉、点击收起，都走这里回到目标位置
    LaunchedEffect(open, dragging, limit) {
        if (dragging) return@LaunchedEffect
        animate(offset, if (open) -limit else 0f, animationSpec = tween(AppMotion.NORMAL, easing = AppMotion.enter)) { v, _ -> offset = v }
    }
    val drag = rememberDraggableState { delta ->
        val next = offset + delta
        // 拉过头时阻尼，手感不生硬
        offset = (if (next < -limit) offset + delta * 0.25f else next).coerceIn(-limit * 1.3f, 0f)
    }
    Box(modifier.layoutId(CellSlot(dividerIndent)).fillMaxWidth().clipToBounds()) {
        if (offset < 0f) Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
            actions.forEach { a ->
                Column(
                    Modifier.width(ActionWidth).fillMaxHeight().background(a.color).throttleClick { group.close(); a.onClick() },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    if (a.icon != null) AppIcon(a.icon, Modifier.padding(bottom = 2.dp), tint = AppColors.textOnBrand)
                    Text(a.text, color = AppColors.textOnBrand, fontSize = AppFonts.caption, maxLines = 1)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(offset.roundToInt(), 0) }.fillMaxWidth().background(background).draggable(
                drag, Orientation.Horizontal, enabled = enabled && actions.isNotEmpty(),
                onDragStarted = { dragging = true; if (group.openKey != key) group.close() },
                onDragStopped = { velocity ->
                    val toOpen = if (abs(velocity) > 600f) velocity < 0 else offset < -limit / 2
                    if (toOpen) group.openKey = key else if (group.openKey == key) group.close()
                    dragging = false
                },
            ),
        ) {
            content()
            // 打开时盖一层：点内容是收起，不触发内容自己的点击
            if (open) Box(Modifier.matchParentSize().clickable { group.close() })
        }
    }
}
