package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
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
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.IntOffset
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

enum class TabBarStyle {
    /** 沉浸光感：悬浮玻璃胶囊，内容从下面透过去 */
    FLOATING,

    /** 通栏平铺：贴底、不透明（信息密度高的后台类页面） */
    FLAT,
}

/** TabBar 占用的底部空间，内容用它做底部内边距 */
object TabBarDefaults {
    /** 悬浮胶囊离屏幕底边的距离：三键导航（安全区高）时整条在按键上方；手势条很细，可以往下借一点 */
    fun floatingBottom(bottomInset: Float): Float = if (bottomInset >= 40f) bottomInset + 8f else maxOf(12f, bottomInset - 8f)

    /** 列表的底部内边距：滚到底时最后一项正好停在 TabBar 上方 */
    fun contentBottom(style: TabBarStyle, bottomInset: Float): Float = when (style) {
        TabBarStyle.FLOATING -> floatingBottom(bottomInset) + FloatingBar.height.value + 16f
        TabBarStyle.FLAT -> 16f
    }
}

/**
 * 底部 TabBar。整页用 [TabScaffold]；只有自己管理内容区时才直接用它。
 * [TabBarStyle.FLOATING] 需要叠在内容上（Box 底部对齐），并把内容容器标记为 [backdrop]。
 * ```
 * Box { Content(Modifier.glassBackdrop(b)); AppTabBar(items, key, bottomInset, Modifier.align(Alignment.BottomCenter), backdrop = b) { key = it.key } }
 * ```
 * @param state 滚动收起，null 不收起
 * @param blur 关闭后用不透明胶囊
 */
@Composable
fun AppTabBar(
    items: List<TabItem>,
    selectedKey: String,
    bottomInset: Float = 0f,
    modifier: Modifier = Modifier,
    style: TabBarStyle = TabBarStyle.FLOATING,
    state: TabBarState? = null,
    backdrop: GlassBackdrop? = null,
    blur: Boolean = true,
    onSelect: (TabItem) -> Unit,
) {
    val select: (TabItem) -> Unit = {
        if (it.key != selectedKey) Kit.core.system.vibrate(HapticType.SELECTION)
        state?.expand()
        onSelect(it)
    }
    when (style) {
        TabBarStyle.FLAT -> FlatTabBar(items, selectedKey, bottomInset, modifier, select)
        TabBarStyle.FLOATING -> {
            val bottom = TabBarDefaults.floatingBottom(bottomInset)
            val bg = AppColors.pageBg
            Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                // 内容在胶囊附近渐隐到页面底色，避免文字与胶囊打架
                Box(
                    Modifier.fillMaxWidth().height(FloatingBar.height + (bottom + 28f).dp)
                        .background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.45f to bg.copy(alpha = 0.55f), 1f to bg.copy(alpha = 0.96f))),
                )
                FloatingTabBar(items, selectedKey, Modifier.fillMaxWidth().padding(bottom = bottom.dp), state, backdrop, blur, select)
            }
        }
    }
}

@Composable
private fun FlatTabBar(items: List<TabItem>, selectedKey: String, bottomInset: Float, modifier: Modifier, onSelect: (TabItem) -> Unit) {
    Column(modifier.fillMaxWidth().background(AppColors.cardBg)) {
        AppDivider()
        Row(Modifier.fillMaxWidth().height(AppDimens.tabBarHeight)) {
            items.forEach { item ->
                val selected = item.key == selectedKey
                val color = if (selected) AppColors.brand else AppColors.textSecondary
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(item) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Box {
                        if (item.iconContent != null) item.iconContent.invoke(selected)
                        else AppIcon(item.icon, size = AppDimens.iconL, tint = color, filled = selected)
                        item.badge?.let { TabBadge(it) }
                    }
                    Text(item.title, maxLines = 1, softWrap = false, style = TextStyle(fontSize = AppFonts.tiny, color = color, fontWeight = FontWeight.Medium))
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
 * 悬浮样式下内容铺满全屏，各页用 [TabBarDefaults.contentBottom] 做列表底部内边距；列表旁写一句
 * [TabBarScrollEffect] 即可随滚动收起。
 * ```
 * TabScaffold(tabs, bottomInset) { key -> when (key) { "home" -> HomeTab(); ... } }
 * ```
 * [requestedKey] 是外部要求切到的 Tab（如 Router.toMain("me")），切换后回调 [onRequestHandled]；不触发 [onTabChanged]，它只表示用户点击。
 */
@Composable
fun TabScaffold(
    items: List<TabItem>,
    bottomInset: Float = 0f,
    initialKey: String = items.first().key,
    onTabChanged: (TabItem) -> Unit = {},
    requestedKey: String? = null,
    onRequestHandled: () -> Unit = {},
    style: TabBarStyle = TabBarStyle.FLOATING,
    state: TabBarState = rememberTabBarState(),
    blur: Boolean = true,
    content: @Composable (key: String) -> Unit,
) {
    val selected = remember { mutableStateOf(initialKey) }
    var visited by remember { mutableStateOf(setOf(initialKey)) }
    val backdrop = rememberGlassBackdrop()
    val select: (TabItem) -> Unit = {
        if (it.key != selected.value) {
            visited = visited + it.key
            selected.value = it.key
            onTabChanged(it)
        }
    }
    LaunchedEffect(requestedKey) {
        if (requestedKey == null) return@LaunchedEffect
        if (items.any { it.key == requestedKey }) {
            visited = visited + requestedKey
            selected.value = requestedKey
            state.expand()
        }
        onRequestHandled()
    }
    val panes: @Composable (Modifier) -> Unit = { m ->
        Box(m.fillMaxWidth().background(AppColors.pageBg).glassBackdrop(backdrop)) {
            CompositionLocalProvider(LocalTabBarState provides if (style == TabBarStyle.FLOATING) state else null) {
                items.forEach { item -> if (item.key in visited) TabPane(item.key, selected, content) }
            }
        }
    }
    if (style == TabBarStyle.FLAT) {
        Column(Modifier.fillMaxSize()) {
            panes(Modifier.weight(1f))
            AppTabBar(items, selected.value, bottomInset, style = style, onSelect = select)
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            panes(Modifier.fillMaxSize())
            AppTabBar(items, selected.value, bottomInset, Modifier.align(Alignment.BottomCenter), state = state, backdrop = backdrop, blur = blur, onSelect = select)
        }
    }
}

/** 未选中的页移出可视区但保留状态。只在布局 / 图层阶段读选中项，切换时不重组页面内容 */
@Composable
private fun TabPane(key: String, selected: State<String>, content: @Composable (String) -> Unit) {
    val shown = animateFloatAsState(if (selected.value == key) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.enter))
    Box(
        Modifier.fillMaxSize().offset { IntOffset(if (selected.value == key) 0 else 20000, 0) }.graphicsLayer { alpha = 0.3f + 0.7f * shown.value },
    ) { TabPaneContent(key, content) }
}

@Composable
private fun TabPaneContent(key: String, content: @Composable (String) -> Unit) = content(key)
