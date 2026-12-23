package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.PathEffect
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

enum class TimelineState { DONE, CURRENT, PENDING }

/**
 * 时间线的一项。
 * @param icon 节点图标；不传时用圆点（[TimelineState.DONE] 为对勾）
 */
@Immutable
data class TimelineItem(val title: String, val time: String = "", val description: String = "", val state: TimelineState = TimelineState.DONE, val icon: IconData? = null)

private val NodeSize = 18.dp

/**
 * 时间线（物流、维修进度、行程）。连线高度跟随内容，未完成的部分为灰色虚线。
 * @param extra 每一项下方的附加内容（图片、按钮）
 */
@Composable
fun Timeline(items: List<TimelineItem>, modifier: Modifier = Modifier, extra: (@Composable (index: Int) -> Unit)? = null) {
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item -> TimelineRow(item, items.getOrNull(i + 1), extra?.let { { it(i) } }) }
    }
}

@Composable
private fun TimelineRow(item: TimelineItem, next: TimelineItem?, extra: (@Composable () -> Unit)?) {
    val pending = item.state == TimelineState.PENDING
    val line = if (next?.state == TimelineState.PENDING) AppColors.divider else AppColors.brand.copy(alpha = 0.4f)
    val dashed = next?.state == TimelineState.PENDING
    Layout(content = {
        TimelineNode(item)
        Column(Modifier.padding(bottom = if (next != null) AppDimens.space5 else 0.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                Text(
                    item.title, Modifier.weight(1f),
                    color = when (item.state) { TimelineState.CURRENT -> AppColors.brand; TimelineState.DONE -> AppColors.textPrimary; TimelineState.PENDING -> AppColors.textSecondary },
                    fontSize = AppFonts.body, lineHeight = 20.sp * AppFonts.scale, fontWeight = if (item.state == TimelineState.CURRENT) FontWeight.Bold else FontWeight.Normal,
                )
                if (item.time.isNotEmpty()) Text(item.time, color = AppColors.textSecondary, fontSize = AppFonts.tiny, lineHeight = 20.sp * AppFonts.scale)
            }
            if (item.description.isNotEmpty()) Text(item.description, color = if (pending) AppColors.disabled else AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 18.sp * AppFonts.scale)
            if (extra != null) Box(Modifier.padding(top = AppDimens.space1)) { extra() }
        }
        if (next != null) Canvas(Modifier.width(1.5.dp)) {
            val x = size.width / 2
            drawLine(line, Offset(x, 0f), Offset(x, size.height), size.width, StrokeCap.Round, if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) else null)
        }
    }) { measurables, constraints ->
        // 连线要和正文一样高：先量正文，再给连线固定高度
        val node = measurables[0].measure(Constraints())
        val left = node.width + AppDimens.space3.roundToPx()
        val body = measurables[1].measure(Constraints(minWidth = constraints.maxWidth - left, maxWidth = constraints.maxWidth - left))
        val height = maxOf(body.height, node.height)
        val top = 1.dp.roundToPx()
        val gap = 3.dp.roundToPx()
        val connector = measurables.getOrNull(2)?.let { m -> (height - node.height - gap * 2).let { h -> if (h > 0) m.measure(Constraints(minHeight = h, maxHeight = h)) else null } }
        layout(constraints.maxWidth, height) {
            node.place(0, top)
            body.place(left, 0)
            connector?.place((node.width - connector.width) / 2, top + node.height + gap)
        }
    }
}

@Composable
private fun TimelineNode(item: TimelineItem) {
    val bg = when (item.state) {
        TimelineState.CURRENT -> AppColors.brand
        TimelineState.DONE -> AppColors.brandSoft
        TimelineState.PENDING -> AppColors.subtleBg
    }
    val fg = when (item.state) {
        TimelineState.CURRENT -> AppColors.textOnBrand
        TimelineState.DONE -> AppColors.brand
        TimelineState.PENDING -> AppColors.disabled
    }
    Box(Modifier.size(NodeSize).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        val icon = item.icon ?: if (item.state == TimelineState.DONE) AppIcons.CHECK else null
        if (icon != null) AppIcon(icon, size = 12.dp, tint = fg) else Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
    }
}
