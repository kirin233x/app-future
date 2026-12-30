package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.window.WindowInfo
import com.carai.app.ui.common.HeaderHeight
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.components.RefreshList
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyListScope
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * 爱车页有 3D 车时的排法：画面从屏幕最上面铺下来，顶栏盖在上面，下面是卡片。
 * - 手指放在画面上是转车，放在卡片上是滚动，画面跟着页面一起走。
 * - 顶栏一开始全透明，往上滑时慢慢出现底色，卡片滑到它下面时正好不透明。
 * - 宽屏：画面固定占左半边，卡片在右边滚动。
 * @param header 顶栏，自己留出状态栏的高度，不要画背景
 * @param headroom 顶栏下面盖在画面上的文字有多高，车排在它下面，转到哪个角度都不会被挡住
 * @param scene 3D 画面；[overlay] 盖在画面上的内容
 */
@Composable
internal fun CarStagePage(
    list: LazyListState, topInset: Float, bottom: Dp, headroom: Dp, refreshing: Boolean, onRefresh: () -> Unit, header: @Composable () -> Unit,
    scene: @Composable (StageArea) -> Unit, overlay: @Composable BoxScope.(StageArea) -> Unit, cards: CardScope.() -> Unit,
) {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val split = window.canSplit
    // 先按标准字号估一个，量到以后再改
    var headerHeight by remember { mutableStateOf(topInset.dp + HeaderHeight + 40.dp) }
    val top = headerHeight + headroom
    // 车竖着的时候，画面里的长度和屏幕差不多宽，要留出这么高
    val room = (window.widthDp * CAR_ROOM).dp
    val height = (top + room + FOOT).coerceIn((window.heightDp * MIN_STAGE).dp, (window.heightDp * MAX_STAGE).dp)
    val opaqueAfter = with(density) { (height - headerHeight).toPx() }
    // 第 0 项是下拉刷新，画面是第 1 项
    val scrolled: () -> Float = {
        when (list.firstVisibleItemIndex) {
            0 -> 0f
            HERO -> list.firstVisibleItemScrollOffset.toFloat()
            else -> Float.MAX_VALUE
        }
    }
    // 顶栏高、屏幕矮时留不出那么高，镜头拉远一点，车不会被裁掉。取整到 0.1，差一点点不用重设镜头
    val zoomOut = if (split) 1f else (ceil(room / (height - top - FOOT).coerceAtLeast(room / 2) * 10) / 10).coerceAtLeast(1f)
    val area = StageArea(headerHeight, top, split, zoomOut, scrolled)
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
            if (split) StageFrame(Modifier.fillMaxSize(), area, scene, overlay)
        }, detail = {
            if (split) CardColumn(list, PaddingValues(start = 12.dp, end = 24.dp), bottom, Modifier.padding(top = headerHeight), AppDimens.space2, refreshing = refreshing, onRefresh = onRefresh, cards = cards)
            else CardColumn(list, readablePadding(), bottom, hero = { StageFrame(Modifier.fillMaxWidth().height(height), area, scene, overlay) }, refreshInset = headerHeight, refreshing = refreshing, onRefresh = onRefresh, cards = cards)
        })
        Box(Modifier.fillMaxWidth().onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) {
            if (!split) Box(Modifier.matchParentSize().graphicsLayer { alpha = (scrolled() / opaqueAfter).coerceIn(0f, 1f) }.background(AppColors.pageBg))
            header()
        }
    }
}

/**
 * 画面上怎么排。
 * @param header 顶栏的高度
 * @param top 车从这里开始排，往上是文字
 * @param zoomOut 镜头要拉远几倍，车才放得下
 * @param split 宽屏，画面不跟着卡片滚动
 * @param scrolled 页面滚动了多少像素，只在绘制时读
 */
internal class StageArea(val header: Dp, val top: Dp, val split: Boolean, val zoomOut: Float, val scrolled: () -> Float)

/** 盖在画面上的文字，往上滑时淡出，不和顶栏叠在一起；看不见以后也点不到 */
@Composable
internal fun FadeOnScroll(area: StageArea, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val distance = with(LocalDensity.current) { FADE.toPx() }
    val shown by remember(area.split, distance) { derivedStateOf { area.split || area.scrolled() < distance } }
    if (!shown) return
    val fade = if (area.split) Modifier else Modifier.graphicsLayer {
        val y = area.scrolled().coerceAtMost(distance)
        translationY = y // 淡出时留在原地
        alpha = 1f - y / distance
    }
    Box(modifier.then(fade)) { content() }
}

/** 画面底边（宽屏再加右边）淡入页面底色，没有明显的边 */
@Composable
private fun StageFrame(modifier: Modifier, area: StageArea, scene: @Composable (StageArea) -> Unit, overlay: @Composable BoxScope.(StageArea) -> Unit) {
    val bg = AppColors.pageBg
    val clear = bg.copy(alpha = 0f)
    Box(modifier.clipToBounds()) {
        scene(area)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FOOT).background(Brush.verticalGradient(listOf(clear, bg))))
        if (area.split) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(48.dp).background(Brush.horizontalGradient(listOf(clear, bg))))
        overlay(area)
    }
}

/** 3D 画面往下多铺一截（超出的部分看不见），车就在 [StageArea.top] 和画面底边的正中间，从哪个角度看都是 */
internal fun Modifier.centerCarBelow(top: Dp): Modifier = layout { measurable, constraints ->
    val height = constraints.maxHeight + (top - FOOT).roundToPx().coerceAtLeast(0)
    val scene = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
    layout(constraints.maxWidth, constraints.maxHeight) { scene.place(0, 0) }
}

/** 一列卡片，[hero] 是最前面铺满宽度的内容。只有几张，全部留着：3D 画面滑出屏幕时不回收，滑回来不用重新加载 */
@Composable
internal fun CardColumn(
    list: LazyListState, sides: PaddingValues, bottom: Dp, modifier: Modifier = Modifier, top: Dp = 0.dp,
    hero: (@Composable () -> Unit)? = null, refreshInset: Dp = 0.dp, refreshing: Boolean, onRefresh: () -> Unit, cards: CardScope.() -> Unit,
) {
    RefreshList(refreshing, onRefresh, modifier, list, PaddingValues(top = top, bottom = (bottom - AppDimens.gap).coerceAtLeast(0.dp)), topInset = refreshInset, beyondBoundsItemCount = 10) {
        if (hero != null) item(key = "hero") { Box(Modifier.padding(bottom = AppDimens.gap)) { hero() } }
        CardScope(this, sides).cards()
    }
}

internal class CardScope(private val list: LazyListScope, private val sides: PaddingValues) {
    fun card(key: String, content: @Composable () -> Unit) = list.item(key = key) { Box(Modifier.padding(sides).padding(bottom = AppDimens.gap)) { content() } }
}

/** 画面在列表里是第几项 */
private const val HERO = 1

/** 画面底部淡出的高度，也是放更新时间的地方 */
private val FOOT = 48.dp
private val FADE = 64.dp
private const val CAR_ROOM = 0.92f
private const val MIN_STAGE = 0.6f
/** 画面最多占屏幕多高，剩下的地方留给手指滚动页面 */
private const val MAX_STAGE = 0.69f
