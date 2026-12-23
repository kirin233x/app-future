package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 宫格入口的一项。
 * @param icon 图标（AppIcons.X）；有 [imageUrl] 时优先显示图片
 * @param badge null 不显示；"" 小红点；其他文字（如 "新"、"3"）
 */
data class EntryItem(
    val key: String,
    val title: String,
    val icon: IconData = AppIcons.GRID,
    val imageUrl: String? = null,
    val badge: String? = null,
)

/** 图标宫格（服务入口、商品分类、我的常用功能）。不是懒加载，适合 ≤ 20 项 */
@Composable
fun EntryGrid(
    items: List<EntryItem>,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    iconSize: Dp = 44.dp,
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

@Composable
private fun EntryCell(item: EntryItem, iconSize: Dp, onClick: () -> Unit) {
    Column(Modifier.throttleClick(onClick = onClick).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(Modifier.size(iconSize).clip(RoundedCornerShape(iconSize / 3)).background(AppColors.brandSoft), contentAlignment = Alignment.Center) {
                if (item.imageUrl != null) AppImage(item.imageUrl, Modifier.size(iconSize))
                else AppIcon(item.icon, size = iconSize * 0.55f, tint = AppColors.brand)
            }
            item.badge?.let { Badge(it, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)) }
        }
        Text(
            item.title,
            Modifier.padding(top = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody, textAlign = TextAlign.Center),
        )
    }
}
