package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import com.carai.app.core.util.Formats
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.views.LengthLimitType

/**
 * 搜索栏。[onClick] 不为 null 时是「假搜索框」（只读，点击跳搜索页，用于首页顶部）；否则可输入。
 */
@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索",
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(18.dp)).background(AppColors.subtleBg)
            .let { if (onClick != null) it.throttleClick(onClick = onClick) else it }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppIcon(AppIcons.SEARCH, size = 18.dp, tint = AppColors.textSecondary)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
            if (onClick == null) {
                BasicTextField(value, onValueChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontSize = AppFonts.caption, color = AppColors.textPrimary))
            }
        }
        if (value.isNotEmpty() && onClick == null) {
            AppIcon(AppIcons.CLOSE, Modifier.clickable { onValueChange("") }, size = 16.dp, tint = AppColors.textSecondary)
        }
        trailing?.invoke()
    }
}

/** 多行输入（发帖、评论、反馈）：右下角字数；长度限制用 Kuikly 的 maxLength（不在 onValueChange 截断，避免光标异常） */
@Composable
fun AppTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    maxLength: Int = 500,
    minHeight: Dp = 120.dp,
) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg).padding(12.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = minHeight)) {
            if (value.isEmpty()) Text(placeholder, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).maxLength(maxLength, LengthLimitType.CHARACTER),
                textStyle = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary),
            )
        }
        Text(
            "${value.length}/$maxLength",
            Modifier.align(Alignment.End),
            style = TextStyle(fontSize = AppFonts.tiny, color = if (value.length >= maxLength) AppColors.danger else AppColors.textSecondary),
        )
    }
}

/** 底部固定操作栏（商品详情「加购 / 购买」、发帖「发布」），自动避让底部安全区 */
@Composable
fun BottomActionBar(bottomInset: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().background(AppColors.cardBg)) {
        AppDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
        Box(Modifier.height(bottomInset.dp))
    }
}
