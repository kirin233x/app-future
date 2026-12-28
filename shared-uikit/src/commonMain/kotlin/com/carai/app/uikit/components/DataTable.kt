package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 数据表：对比几个数、列参数。列宽按每列最长的内容估算，放不下就整张表横向滚动，不压缩成一个字一行。
 * ```
 * DataTable(listOf("", "这周", "上周"), listOf(listOf("里程", "128 km", "140 km")))
 * ```
 * @param rows 每一行的格子数要和 [header] 一样
 * @param aligns 每一列的对齐，默认第一列靠左、其余靠右
 * @param cell 自己画格子，[row] 是 -1 时是表头；要用给的 modifier（列宽和边距）
 */
@Composable
fun DataTable(
    header: List<String>, rows: List<List<String>>, modifier: Modifier = Modifier,
    aligns: List<TextAlign> = List(header.size) { if (it == 0) TextAlign.Start else TextAlign.End },
    cell: @Composable (row: Int, column: Int, modifier: Modifier, align: TextAlign) -> Unit = { row, column, m, align ->
        Text(
            if (row < 0) header[column] else rows[row][column], m, fontSize = AppFonts.caption, textAlign = align,
            color = if (row < 0) AppColors.textSecondary else AppColors.textPrimary, fontWeight = if (row < 0) FontWeight.SemiBold else null,
        )
    },
) {
    val scale = AppFonts.caption.value
    val wanted = remember(header, rows, scale) { header.indices.map { c -> (maxOf(widthOf(header[c]), rows.maxOfOrNull { widthOf(it[c]) } ?: 0f) * scale + PADDING).coerceIn(MIN_COLUMN, MAX_COLUMN) } }
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg)) {
        // 有空余就按比例撑满
        val stretch = (maxWidth.value / wanted.sum()).coerceAtLeast(1f)
        val table: @Composable () -> Unit = {
            Column {
                for (row in -1 until rows.size) {
                    if (row >= 0) AppDivider(Modifier.width((wanted.sum() * stretch).dp))
                    Row { wanted.forEachIndexed { c, w -> cell(row, c, Modifier.width((w * stretch).dp).padding(horizontal = AppDimens.space3, vertical = AppDimens.space2), aligns[c]) } }
                }
            }
        }
        if (stretch > 1f) table() else SideScroll(table)
    }
}

/** Kuikly 没有 horizontalScroll，用只有一项的 LazyRow */
@Composable
internal fun SideScroll(content: @Composable () -> Unit) = LazyRow(Modifier.fillMaxWidth()) { item { content() } }

/** 最长一行大约几个汉字宽 */
private fun widthOf(cell: String): Float = cell.split('\n').maxOf { line -> line.fold(0f) { w, c -> w + if (c.code < 0x2E80) 0.6f else 1f } }

private const val PADDING = 24
private const val MIN_COLUMN = 56f
private const val MAX_COLUMN = 220f
