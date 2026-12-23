package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.interaction.MutableInteractionSource
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import androidx.compose.runtime.remember
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.page.Kit

/**
 * 侧边导航：折叠屏展开、平板、手机横屏时代替底部 TabBar（[TabScaffold] 会自动切换，一般不用直接写）。
 * 各项垂直居中，拇指够得到；窗口很矮时间距自动收紧。
 */
@Composable
fun NavRail(items: List<TabItem>, selectedKey: String, modifier: Modifier = Modifier, onSelect: (TabItem) -> Unit) {
    val index = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val brand = AppColors.brand
    val dark = AppColors.isDark
    Box(modifier.width(TabBarDefaults.railWidth).fillMaxHeight().background(AppColors.cardBg), contentAlignment = Alignment.Center) {
        Box {
            Box(
                Modifier.width(TabBarDefaults.railWidth).height(ItemHeight).then(rememberNativeMotion(index, MotionCurve.Bouncy))
                    .graphicsLayer { translationY = size.height * index },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.padding(horizontal = 10.dp, vertical = 3.dp).fillMaxWidth().fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(brand.copy(alpha = if (dark) 0.30f else 0.14f), brand.copy(alpha = if (dark) 0.16f else 0.07f))), RoundedCornerShape(18.dp)),
                )
            }
            Column { items.forEach { RailItem(it, it.key == selectedKey, onSelect) } }
        }
    }
}

@Composable
private fun RailItem(item: TabItem, selected: Boolean, onSelect: (TabItem) -> Unit) {
    val color = if (selected) AppColors.brand else AppColors.textPrimary.copy(alpha = 0.62f)
    Column(
        Modifier.width(TabBarDefaults.railWidth).height(ItemHeight).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            if (!selected) Kit.core.system.vibrate(HapticType.SELECTION)
            onSelect(item)
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Box {
            if (item.iconContent != null) item.iconContent.invoke(selected) else AppIcon(item.icon, size = AppDimens.iconL, tint = color, filled = selected)
            item.badge?.let { TabBadge(it) }
        }
        Text(item.title, maxLines = 1, softWrap = false, style = TextStyle(fontSize = AppFonts.tiny, color = color, fontWeight = FontWeight.Medium))
    }
}

// 5 项 × 58 = 290，手机横屏（约 320~390 高）也放得下
private val ItemHeight = 58.dp
