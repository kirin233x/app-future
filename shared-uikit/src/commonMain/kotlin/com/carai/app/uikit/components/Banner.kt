package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Banner 的一项 */
data class BannerItem(val imageUrl: String, val link: String? = null, val title: String? = null)

/**
 * 轮播图：自动播放（用户拖动时暂停）、指示点、点击回调。
 * 自动播放到最后一张后回到第一张；[items] 只有 1 张时不轮播。
 * 不要用 Int.MAX_VALUE 虚拟页做无限循环：Kuikly 的 Pager 把「页码 × 页宽」转成 Int，会溢出导致滚动位置错乱。
 */
@Composable
fun Banner(
    items: List<BannerItem>,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 2.4f,
    autoPlayMs: Long = 4000,
    onClick: (BannerItem) -> Unit = {},
) {
    if (items.isEmpty()) return
    val loop = items.size > 1
    val state = rememberPagerState { items.size }
    if (loop && autoPlayMs > 0) {
        LaunchedEffect(state.currentPage, state.isScrollInProgress, items.size) {
            if (state.isScrollInProgress) return@LaunchedEffect
            delay(autoPlayMs)
            state.animateScrollToPage((state.currentPage + 1) % items.size)
        }
    }
    Box(modifier.fillMaxWidth().aspectRatio(aspectRatio).clip(RoundedCornerShape(AppDimens.radiusCard))) {
        HorizontalPager(state, Modifier.fillMaxSize()) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            AppImage(item.imageUrl, Modifier.fillMaxSize().clickable { onClick(item) })
        }
        if (loop) {
            PageIndicator(items.size, state.currentPage, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
    }
}

/** 指示点：当前页为长条 */
@Composable
fun PageIndicator(count: Int, current: Int, modifier: Modifier = Modifier, activeColor: Color = Color.White, inactiveColor: Color = Color(0x80FFFFFF)) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            val active = i == current
            Box(Modifier.height(4.dp).width(if (active) 14.dp else 4.dp).clip(RoundedCornerShape(2.dp)).background(if (active) activeColor else inactiveColor))
        }
    }
}
