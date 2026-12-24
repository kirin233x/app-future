package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.animateDpAsState
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.PageSize
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** 指示器样式 */
enum class SwiperIndicator { NONE, DOT, BAR, NUMBER }

/** 循环播放时首尾各复制的圈数。总页数保持很小：Kuikly 的 Pager 把「页码 × 页宽」转成 Int，页数过大会溢出 */
private const val LoopRounds = 20

/**
 * 轮播容器：自动播放（手指按住时暂停）、首尾循环、露出两侧、缩放、四种指示器。图片轮播直接用 [Banner]。
 * @param loop 首尾相接；[count] 为 1 时自动不循环不播放
 * @param autoPlayMs 自动播放间隔，0 = 不自动播放
 * @param peek 两侧露出相邻页的宽度（卡片式）
 * @param sideScale 相邻页的缩放，1 = 不缩放
 * @param indicatorOutside 指示器放在内容下方而不是压在内容上（内容是浅色卡片时用）
 * @param initialPage 第一次显示时停在第几页；布局切换会重建轮播时，用它和 [onPageChange] 接着看原来那页
 * ```
 * Swiper(cards.size, Modifier.height(160.dp), peek = 24.dp, sideScale = 0.92f) { i -> CardView(cards[i]) }
 * ```
 */
@Composable
fun Swiper(
    count: Int,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
    autoPlayMs: Long = 0,
    peek: Dp = 0.dp,
    spacing: Dp = 0.dp,
    sideScale: Float = 1f,
    indicator: SwiperIndicator = SwiperIndicator.DOT,
    indicatorOutside: Boolean = false,
    initialPage: Int = 0,
    onPageChange: (Int) -> Unit = {},
    page: @Composable (index: Int) -> Unit,
) {
    if (count <= 0) return
    val looping = loop && count > 1
    val total = if (looping) count * LoopRounds else count
    val state = rememberPagerState(initialPage = (if (looping) total / 2 else 0) + initialPage.coerceIn(0, count - 1)) { total }
    val changed by rememberUpdatedState(onPageChange)
    val current = state.currentPage % count
    LaunchedEffect(current) { changed(current) }
    // 用循环而不是把滚动状态当 key：自动翻页本身也会改变滚动状态，当 key 会把正在进行的翻页动画取消掉
    if (count > 1) LaunchedEffect(state, total, autoPlayMs) {
        while (true) {
            snapshotFlow { state.isScrollInProgress }.first { !it }
            // 停稳后靠近两端就跳回中间同一张，看不出变化
            if (looping && (state.currentPage < count || state.currentPage >= total - count)) state.scrollToPage(total / 2 + state.currentPage % count)
            // 等待期间手指滑动了就重新计时
            val touch: suspend () -> Unit = { snapshotFlow { state.isScrollInProgress }.first { it } }
            if (autoPlayMs <= 0) {
                touch()
                continue
            }
            if (withTimeoutOrNull(autoPlayMs) { touch() } != null) continue
            try {
                state.animateScrollToPage(if (looping) state.currentPage + 1 else (state.currentPage + 1) % count, animationSpec = tween(500, easing = AppMotion.standard))
            } catch (e: CancellationException) {
                // 翻页途中被手指打断：只结束这次动画；轮播自己销毁时继续抛出
                currentCoroutineContext().ensureActive()
            }
        }
    }
    val pager = @Composable { m: Modifier ->
        HorizontalPager(state, m, contentPadding = PaddingValues(horizontal = peek), pageSpacing = spacing, beyondViewportPageCount = 1) { index ->
            val scaled = if (sideScale >= 1f) Modifier else Modifier.graphicsLayer {
                val distance = abs((state.currentPage - index) + state.currentPageOffsetFraction).coerceAtMost(1f)
                val s = 1f - (1f - sideScale) * distance
                scaleX = s
                scaleY = s
            }
            Box(Modifier.fillMaxSize().then(scaled)) { page(index % count) }
        }
    }
    val showIndicator = indicator != SwiperIndicator.NONE && count > 1
    if (indicatorOutside) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            pager(Modifier.fillMaxWidth().weight(1f))
            if (showIndicator) SwiperIndicatorView(indicator, count, current, Modifier.padding(top = AppDimens.space2), AppColors.brand, AppColors.disabled.copy(alpha = 0.5f))
        }
    } else {
        Box(modifier.fillMaxWidth()) {
            pager(Modifier.fillMaxSize())
            if (showIndicator) SwiperIndicatorView(
                indicator, count, current,
                Modifier.align(if (indicator == SwiperIndicator.NUMBER) Alignment.BottomEnd else Alignment.BottomCenter).padding(end = if (indicator == SwiperIndicator.NUMBER) peek + 10.dp else 0.dp, bottom = 10.dp),
                Color.White, Color.White.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun SwiperIndicatorView(style: SwiperIndicator, count: Int, current: Int, modifier: Modifier, active: Color, inactive: Color) {
    when (style) {
        SwiperIndicator.DOT -> PageIndicator(count, current, modifier, active, inactive)
        SwiperIndicator.BAR -> {
            // 单条轨道 + 滑块，页数多时比一排点更清爽
            val width = 40.dp
            val x by animateFloatAsState(current.toFloat() / count, tween(AppMotion.NORMAL, easing = AppMotion.standard))
            Canvas(modifier.size(width, 3.dp)) {
                val r = size.height / 2
                drawLine(inactive, Offset(r, r), Offset(size.width - r, r), size.height, StrokeCap.Round)
                drawLine(active, Offset(size.width * x + r, r), Offset(size.width * (x + 1f / count) - r, r), size.height, StrokeCap.Round)
            }
        }
        SwiperIndicator.NUMBER -> Box(modifier.height(20.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x66000000)).padding(horizontal = AppDimens.space2), contentAlignment = Alignment.Center) {
            Text("${current + 1} / $count", color = Color.White, fontSize = AppFonts.tiny, maxLines = 1)
        }
        SwiperIndicator.NONE -> Unit
    }
}

/** 指示点：当前页为长条，切换时宽度和颜色平滑过渡 */
@Composable
fun PageIndicator(count: Int, current: Int, modifier: Modifier = Modifier, activeColor: Color = Color.White, inactiveColor: Color = Color(0x80FFFFFF)) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
        repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 14.dp else 5.dp, tween(AppMotion.NORMAL, easing = AppMotion.standard))
            val color by animateColorAsState(if (i == current) activeColor else inactiveColor, tween(AppMotion.NORMAL))
            Box(Modifier.size(width, 5.dp).clip(CircleShape).background(color))
        }
    }
}

/**
 * 横划卡片：固定宽度的卡片横向滑动，松手吸附到卡片起点。整行通栏放置，左右边距用 [contentPadding]。
 * @param itemWidth 卡片宽度，留出一点下一张的边缘提示可以滑动
 */
@Composable
fun HorizontalCards(
    count: Int,
    itemWidth: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = AppDimens.space3,
    contentPadding: PaddingValues = PaddingValues(horizontal = AppDimens.pagePadding),
    item: @Composable (index: Int) -> Unit,
) {
    if (count <= 0) return
    val state = rememberPagerState { count }
    HorizontalPager(state, modifier.fillMaxWidth(), contentPadding = contentPadding, pageSize = PageSize.Fixed(itemWidth), pageSpacing = spacing, beyondViewportPageCount = 2, verticalAlignment = Alignment.Top) { item(it) }
}
