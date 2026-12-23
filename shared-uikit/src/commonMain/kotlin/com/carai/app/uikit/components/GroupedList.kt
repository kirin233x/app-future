package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyItemScope
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 分组列表的一组 */
@Immutable
data class ListGroup<T>(val title: String, val items: List<T>, val key: Any = title)

/**
 * 吸顶分组列表（城市、通讯录、按月份的账单）：组标题滚动时停在顶部，被下一组顶走。
 * @param key 组内数据的唯一标识，要在整个列表里唯一
 * @param cardStyle true = 每组是圆角卡片；false = 通栏白底
 * @param header 自定义组标题；背景必须不透明，否则吸顶时会和内容重叠
 * ```
 * GroupedList(groups, key = { it.id }) { city -> ListItem(city.name, onClick = { pick(city) }) }
 * ```
 */
@Composable
fun <T> GroupedList(
    groups: List<ListGroup<T>>,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    key: ((T) -> Any)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    cardStyle: Boolean = false,
    dividerIndent: Dp = CellPadding,
    background: Color = AppColors.pageBg,
    header: @Composable (ListGroup<T>) -> Unit = { GroupHeader(it.title, background) },
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    val radius = if (cardStyle) AppDimens.radiusCard else 0.dp
    LazyColumn(modifier.fillMaxSize(), state, contentPadding) {
        groups.forEach { group ->
            stickyHeader(key = "header-${group.key}", contentType = "header") { header(group) }
            items(group.items.size, key = key?.let { k -> { i: Int -> k(group.items[i]) } }, contentType = { "item" }) { i ->
                val top = if (i == 0) radius else 0.dp
                val bottom = if (i == group.items.lastIndex) radius else 0.dp
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(AppColors.cardBg)) {
                    if (i > 0) AppDivider(indent = dividerIndent)
                    CompositionLocalProvider(LocalInCellGroup provides true) { itemContent(group.items[i]) }
                }
            }
        }
    }
}

/** 默认组标题 */
@Composable
fun GroupHeader(title: String, background: Color = AppColors.pageBg, trailing: String = "") {
    Row(Modifier.fillMaxWidth().background(background).height(36.dp).padding(horizontal = CellPadding), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = AppColors.textSecondary, fontSize = AppFonts.caption, fontWeight = FontWeight.Medium, maxLines = 1)
        if (trailing.isNotEmpty()) Text(trailing, color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
    }
}
