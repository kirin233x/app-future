package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.GridMath
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 左右两列的信息行：标签定宽左对齐，值可换行。多组键值用 [Descriptions] */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = AppColors.textBody) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.width(96.dp), color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 20.sp * AppFonts.scale)
        Text(value, Modifier.weight(1f), color = valueColor, fontSize = AppFonts.caption, lineHeight = 20.sp * AppFonts.scale)
    }
}

/**
 * 描述列表的一项。
 * @param span 占几列（地址等长内容传 2）
 * @param onCopy 不为空时值后面显示复制图标（订单号、VIN）
 */
@Immutable
data class DescriptionItem(val label: String, val value: String, val span: Int = 1, val onCopy: (() -> Unit)? = null)

/**
 * 描述列表（订单信息、车辆参数）。
 * - 默认：标签在左、值靠右，适合订单详情
 * - [columns] ≥ 2：标签在上、值在下的多列排布，适合参数表
 * ```
 * Descriptions(listOf(DescriptionItem("订单号", no, onCopy = { copy(no) }), DescriptionItem("下单时间", time)))
 * ```
 */
@Composable
fun Descriptions(items: List<DescriptionItem>, modifier: Modifier = Modifier, columns: Int = 1) {
    if (columns <= 1) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            items.forEach { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                    Text(item.label, color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 20.sp * AppFonts.scale)
                    DescriptionValue(item, Modifier.weight(1f), TextAlign.End)
                }
            }
        }
        return
    }
    val rows = GridMath.packRows(items.map { it.span }, columns)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                val used = row.sumOf { items[it].span.coerceIn(1, columns) }
                row.forEach { i ->
                    val item = items[i]
                    Column(Modifier.weight(item.span.coerceIn(1, columns).toFloat()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.label, color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 20.sp * AppFonts.scale)
                        DescriptionValue(item, Modifier.fillMaxWidth(), TextAlign.Start)
                    }
                }
                if (used < columns) Spacer(Modifier.weight((columns - used).toFloat()))
            }
        }
    }
}

@Composable
private fun DescriptionValue(item: DescriptionItem, modifier: Modifier, align: TextAlign) {
    Row(modifier, horizontalArrangement = if (align == TextAlign.End) Arrangement.End else Arrangement.Start) {
        Text(item.value.ifEmpty { "-" }, Modifier.weight(1f, fill = false), color = AppColors.textPrimary, fontSize = AppFonts.caption, lineHeight = 20.sp * AppFonts.scale, textAlign = align)
        if (item.onCopy != null) {
            Box(Modifier.a11y(i18n("common_copy")).throttleClick(onClick = item.onCopy).height(20.dp).padding(start = AppDimens.space2), contentAlignment = Alignment.Center) {
                AppIcon(AppIcons.COPY, size = 14.dp, tint = AppColors.textSecondary)
            }
        }
    }
}
