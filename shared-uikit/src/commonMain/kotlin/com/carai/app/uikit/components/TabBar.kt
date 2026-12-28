package com.carai.app.uikit.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.core.window.NavPlacement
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
import com.carai.app.uikit.util.ReleaseWhenHidden
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.hiddenFromReader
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
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp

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

/**
 * 和 Tab 隔开的一个圆钮，如助手、扫码：点击是执行动作，不切换 Tab，也没有选中状态。侧边导航时放在最下面。
 * @param label 不显示，给读屏软件读
 * @param badge 同 [TabItem.badge]
 * @param modifier 挂在圆钮上，如引导的锚点
 */
class TabAction(
    val icon: IconData,
    val label: String,
    val badge: String? = null,
    val modifier: Modifier = Modifier,
    val onClick: () -> Unit,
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

    /** 侧边导航宽度 */
    val railWidth = 84.dp

    /**
     * 列表的底部内边距：滚到底时最后一项正好停在 TabBar 上方。
     * @param placement 传 `LocalWindowInfo.current.navPlacement`，侧边导航时底部不用让位
     */
    fun contentBottom(style: TabBarStyle, bottomInset: Float, placement: NavPlacement = NavPlacement.BOTTOM): Float = if (placement == NavPlacement.RAIL) bottomInset + 16f else when (style) {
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
 * @param action 右侧单独的圆钮，只有 [TabBarStyle.FLOATING] 支持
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
    action: TabAction? = null,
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
                FloatingTabBar(items, selectedKey, Modifier.fillMaxWidth().padding(bottom = bottom.dp), state, backdrop, blur, action, select)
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
                    Modifier.weight(1f).fillMaxHeight().a11y(selected = selected).clickable(role = Role.Button) { onSelect(item) },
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

/**
 * Tab 主框架：内容区 + 底部 TabBar。Tab 页面首次选中才组合，之后保持（切回不重建状态）。
 * 悬浮样式下内容铺满全屏，各页用 [TabBarDefaults.contentBottom] 做列表底部内边距；列表旁写一句
 * [TabBarScrollEffect] 即可随滚动收起。
 * ```
 * TabScaffold(tabs, bottomInset) { key -> when (key) { "home" -> HomeTab(); ... } }
 * ```
 * 窗口够宽（折叠屏展开、平板）或很矮（手机横屏）时自动换成左侧导航，[adaptive] = false 关闭；内容区不重建，滚动位置和输入都保留。
 * [onSelected] 每次换 Tab 都回调，第一次显示时也会。
 * [action] 是和 Tab 隔开的一个圆钮（助手、扫码），见 [TabAction]。
 * [requestedKey] 是外部要求切到的 Tab（如 Router.toMain("service")），切换后回调 [onRequestHandled]；不触发 [onTabChanged]，它只表示用户点击。
 */
@Composable
fun TabScaffold(
    items: List<TabItem>,
    bottomInset: Float = 0f,
    initialKey: String = items.first().key,
    onTabChanged: (TabItem) -> Unit = {},
    onSelected: (key: String) -> Unit = {},
    requestedKey: String? = null,
    onRequestHandled: () -> Unit = {},
    style: TabBarStyle = TabBarStyle.FLOATING,
    state: TabBarState = rememberTabBarState(),
    blur: Boolean = true,
    adaptive: Boolean = true,
    action: TabAction? = null,
    content: @Composable (key: String) -> Unit,
) {
    val window = LocalWindowInfo.current
    val rail = adaptive && window.navPlacement == NavPlacement.RAIL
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
    LaunchedEffect(selected.value) { onSelected(selected.value) }
    // 两种形态共用同一个内容节点，只改边距：折叠 / 展开时各 Tab 的状态才不会丢
    val flatBar = if (!rail && style == TabBarStyle.FLAT) AppDimens.tabBarHeight + bottomInset.dp + 1.dp else 0.dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(start = if (rail) TabBarDefaults.railWidth else 0.dp, bottom = flatBar)) {
            Box(Modifier.fillMaxSize().background(AppColors.pageBg).clipToBounds().glassBackdrop(backdrop)) {
                CompositionLocalProvider(
                    LocalTabBarState provides if (!rail && style == TabBarStyle.FLOATING) state else null,
                    LocalWindowInfo provides if (rail) window.inset(left = TabBarDefaults.railWidth.value) else window,
                ) {
                    items.forEach { item -> if (item.key in visited) TabPane(item.key, selected, content) }
                }
            }
        }
        if (rail) NavRail(items, selected.value, Modifier.align(Alignment.CenterStart), bottomInset, action, onSelect = select)
        else AppTabBar(items, selected.value, bottomInset, Modifier.align(Alignment.BottomCenter), style, state = if (style == TabBarStyle.FLOATING) state else null, backdrop = backdrop, blur = blur, action = action, onSelect = select)
    }
}

/**
 * 所在的 Tab 当前是否选中。未选中的 Tab 仍在组合中，循环动画、轮询、自动跳转要先看它：
 * `val active = LocalTabActive.current; LaunchedEffect(Unit) { snapshotFlow { active.value }.collect { … } }`
 */
val LocalTabActive = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }

/**
 * 未选中的页移出可视区但保留状态，读屏也读不到。切换时只重组这一层，不重组页面内容。
 * 切换不做整页淡入：整页半透明要离屏合成，首次进入时又正好在创建页面，反而显得卡。
 */
@Composable
private fun TabPane(key: String, selected: State<String>, content: @Composable (String) -> Unit) {
    val active = remember(key) { derivedStateOf { selected.value == key } }
    Box(Modifier.fillMaxSize().hiddenFromReader(!active.value).offset { IntOffset(if (active.value) 0 else 20000, 0) }) {
        CompositionLocalProvider(LocalTabActive provides active) { ReleaseWhenHidden(active) { TabPaneContent(key, content) } }
    }
}

@Composable
private fun TabPaneContent(key: String, content: @Composable (String) -> Unit) = content(key)
