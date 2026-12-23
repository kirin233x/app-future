package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 宫格入口的一项。
 * @param icon 图标（AppIcons.X）；有 [imageUrl] 时优先显示图片
 * @param badge null 不显示；"" 小红点；其他文字（如 "新"、"3"）
 * @param tint 图标与底色的主色，null 用品牌色
 */
data class EntryItem(
    val key: String,
    val title: String,
    val icon: IconData = AppIcons.GRID,
    val imageUrl: String? = null,
    val badge: String? = null,
    val tint: Color? = null,
)

/** 图标宫格（服务入口、商品分类、我的常用功能）。不是懒加载，适合 ≤ 20 项；更多用 [PagedEntryGrid] */
@Composable
fun EntryGrid(
    items: List<EntryItem>,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    iconSize: Dp = 48.dp,
    rowSpacing: Dp = 16.dp,
    onClick: (EntryItem) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(rowSpacing)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until columns) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        row.getOrNull(i)?.let { EntryCell(it, iconSize) { onClick(it) } }
                    }
                }
            }
        }
    }
}

/**
 * 可左右翻页的宫格 + 圆点指示器（金刚位入口多于两行时）。只有一页时与 [EntryGrid] 一样。
 * ```
 * PagedEntryGrid(entries, rows = 2) { openLink(it.key) }
 * ```
 */
@Composable
fun PagedEntryGrid(items: List<EntryItem>, modifier: Modifier = Modifier, rows: Int = 2, columns: Int = 4, iconSize: Dp = 48.dp, onClick: (EntryItem) -> Unit) {
    val pages = remember(items, rows, columns) { items.chunked(rows * columns) }
    if (pages.size <= 1) { EntryGrid(items, modifier, columns, iconSize, onClick = onClick); return }
    val pager = rememberPagerState { pages.size }
    // Pager 需要确定的高度：图标 + 文字，行间距 16
    val height = (iconSize + EntryLabelHeight) * rows + 16.dp * (rows - 1) + BadgeOverflow
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(height), key = { it }) { EntryGrid(pages[it], Modifier.padding(top = BadgeOverflow), columns = columns, iconSize = iconSize, onClick = onClick) }
        PageDots(pages.size, Modifier.padding(top = AppDimens.space3)) { pager.currentPage + pager.currentPageOffsetFraction }
    }
}

private val EntryLabelHeight = 26.dp

/** Pager 会裁剪内容，给第一行探出图标的角标留位置 */
private val BadgeOverflow = 6.dp

@Composable
private fun EntryCell(item: EntryItem, iconSize: Dp, onClick: () -> Unit) {
    val tint = item.tint ?: AppColors.brand
    val dark = AppColors.isDark
    Column(Modifier.fillMaxWidth().throttleClick(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(
                Modifier.size(iconSize).clip(RoundedCornerShape(iconSize / 3))
                    // 上深下浅的同色渐变，比纯色块更有体积感
                    .background(Brush.verticalGradient(listOf(tint.copy(alpha = if (dark) 0.28f else 0.14f), tint.copy(alpha = if (dark) 0.14f else 0.06f)))),
                contentAlignment = Alignment.Center,
            ) {
                if (item.imageUrl != null) AppImage(item.imageUrl, Modifier.size(iconSize))
                else AppIcon(item.icon, size = iconSize / 2, tint = tint)
            }
            item.badge?.let { Badge(it, Modifier.align(Alignment.TopEnd).offset(x = if (it.isEmpty()) 2.dp else 8.dp, y = if (it.isEmpty()) (-2).dp else (-5).dp)) }
        }
        Box(Modifier.height(EntryLabelHeight).padding(horizontal = 2.dp), contentAlignment = Alignment.BottomCenter) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody, textAlign = TextAlign.Center),
            )
        }
    }
}
