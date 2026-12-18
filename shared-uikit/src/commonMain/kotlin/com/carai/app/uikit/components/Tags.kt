package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 小标签（「新品」「官方」「#话题」）：[color] 为文字色，背景取同色 12% 透明度 */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = AppColors.brand, filled: Boolean = true) {
    val m = if (filled) modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.12f))
    else modifier.clip(RoundedCornerShape(4.dp)).border(0.5.dp, color, RoundedCornerShape(4.dp))
    Text(text, m.padding(horizontal = 6.dp, vertical = 2.dp), style = TextStyle(fontSize = AppFonts.tiny, color = color))
}

/** 可选中的胶囊（规格、筛选、话题选择） */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val bg = if (selected) AppColors.brandSoft else AppColors.subtleBg
    val fg = when {
        !enabled -> AppColors.disabled
        selected -> AppColors.brand
        else -> AppColors.textBody
    }
    var m = modifier.clip(shape).background(bg)
    if (selected) m = m.border(1.dp, AppColors.brand, shape)
    Text(text, m.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp), style = TextStyle(fontSize = AppFonts.caption, color = fg))
}

/**
 * 胶囊组（自动换行）。[multiSelect] = false 时单选（再次点击已选项不取消）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipGroup(
    options: List<String>,
    selected: Set<Int>,
    onChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    multiSelect: Boolean = false,
    disabled: Set<Int> = emptySet(),
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, text ->
            Chip(text, i in selected, enabled = i !in disabled) {
                onChange(
                    when {
                        !multiSelect -> setOf(i)
                        i in selected -> selected - i
                        else -> selected + i
                    },
                )
            }
        }
    }
}
