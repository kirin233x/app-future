package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * Tab 定义。
 * @param icon 矢量图标（AppIcons.X），选中自动换实心；需要图片时传 [iconContent]
 * @param badge null 不显示；"" 显示小红点；其他显示数字 / 文字
 */
data class TabItem(
    val key: String,
    val title: String,
    val icon: IconData = AppIcons.GRID,
    val badge: String? = null,
    val iconContent: (@Composable (selected: Boolean) -> Unit)? = null,
)

/** 底部 TabBar（自动避让底部安全区） */
@Composable
fun AppTabBar(items: List<TabItem>, selectedKey: String, bottomInset: Float = 0f, onSelect: (TabItem) -> Unit) {
    Column(Modifier.fillMaxWidth().background(AppColors.cardBg)) {
        AppDivider()
        Row(Modifier.fillMaxWidth().height(AppDimens.tabBarHeight)) {
            items.forEach { item ->
                val selected = item.key == selectedKey
                val color = if (selected) AppColors.brand else AppColors.textSecondary
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box {
                            if (item.iconContent != null) item.iconContent.invoke(selected)
                            else AppIcon(item.icon, size = AppDimens.iconL, tint = color, filled = selected)
                            item.badge?.let { Badge(it, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-2).dp)) }
                        }
                        Text(
                            item.title,
                            style = TextStyle(fontSize = AppFonts.tiny, color = color, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
                        )
                    }
                }
            }
        }
        Box(Modifier.height(bottomInset.dp))
    }
}

/** 角标：空串 = 小红点 */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    if (text.isEmpty()) {
        Box(modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFE5484D)).padding(4.dp))
    } else {
        Text(
            text,
            modifier = modifier.widthIn(min = 16.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE5484D)).padding(horizontal = 4.dp),
            style = TextStyle(fontSize = 10.sp, color = Color.White, textAlign = TextAlign.Center),
        )
    }
}

/**
 * Tab 主框架：内容区 + 底部 TabBar。Tab 页面首次选中才组合，之后保持（切回不重建状态）。
 * ```
 * TabScaffold(tabs, bottomInset) { key -> when (key) { "home" -> HomeTab(); ... } }
 * ```
 * [requestedKey] 是外部要求切到的 Tab（如 Router.toMain("me")），切换后回调 [onRequestHandled]。
 */
@Composable
fun TabScaffold(
    items: List<TabItem>,
    bottomInset: Float = 0f,
    initialKey: String = items.first().key,
    onTabChanged: (TabItem) -> Unit = {},
    requestedKey: String? = null,
    onRequestHandled: () -> Unit = {},
    content: @Composable (key: String) -> Unit,
) {
    var selected by remember { mutableStateOf(initialKey) }
    val visited = remember { mutableSetOf(initialKey) }
    LaunchedEffect(requestedKey) {
        if (requestedKey == null) return@LaunchedEffect
        if (items.any { it.key == requestedKey }) {
            visited += requestedKey
            selected = requestedKey
        }
        onRequestHandled()
    }
    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            items.forEach { item ->
                if (item.key in visited) {
                    // 未选中的 Tab 移出可视区但保留组合状态
                    val hidden = item.key != selected
                    Box(Modifier.fillMaxSize().let { if (hidden) it.offset(x = 10000.dp) else it }) { content(item.key) }
                }
            }
        }
        AppTabBar(items, selected, bottomInset) {
            visited += it.key
            if (it.key != selected) {
                selected = it.key
                onTabChanged(it)
            }
        }
    }
}
