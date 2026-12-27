package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** Banner 的一项 */
data class BannerItem(val imageUrl: String, val link: String? = null, val title: String? = null)

/**
 * 图片轮播：自动播放（拖动时暂停）、首尾循环、指示器、点击回调；只有 1 张时静止。
 * 自定义内容的轮播用 [Swiper]。
 * @param showTitle 底部显示 [BannerItem.title]，带渐变遮罩保证可读
 * @param peek > 0 时为卡片式：露出两侧相邻图片
 * @param itemModifier 加在每一张上，如曝光：`Modifier.exposure(exposure, it.link)`
 */
@Composable
fun Banner(
    items: List<BannerItem>,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 2.4f,
    autoPlayMs: Long = 4000,
    indicator: SwiperIndicator = SwiperIndicator.DOT,
    peek: Dp = 0.dp,
    showTitle: Boolean = false,
    initialPage: Int = 0,
    onPageChange: (Int) -> Unit = {},
    itemModifier: @Composable (BannerItem) -> Modifier = { Modifier },
    onClick: (BannerItem) -> Unit = {},
) {
    if (items.isEmpty()) return
    val shape = RoundedCornerShape(AppDimens.radiusCard)
    val card = peek > 0.dp
    Swiper(
        items.size, modifier.fillMaxWidth().aspectRatio(aspectRatio).let { if (card) it else it.clip(shape) },
        autoPlayMs = autoPlayMs, peek = peek, sideScale = if (card) 0.92f else 1f, indicator = indicator, initialPage = initialPage, onPageChange = onPageChange,
    ) { i ->
        val item = items[i]
        Box(itemModifier(item).let { if (card) it.clip(shape) else it }.fillMaxSize().clickable(role = Role.Button) { onClick(item) }) {
            AppImage(item.imageUrl, Modifier.fillMaxSize())
            if (showTitle && item.title != null) {
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                        .padding(start = AppDimens.space4, end = AppDimens.space4, top = AppDimens.space6, bottom = if (indicator == SwiperIndicator.NUMBER) 10.dp else 22.dp),
                ) {
                    Text(item.title, color = Color.White, fontSize = AppFonts.body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
