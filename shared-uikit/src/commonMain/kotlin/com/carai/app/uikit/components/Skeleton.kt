package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.animation.core.LinearEasing
import com.tencent.kuikly.compose.animation.core.RepeatMode
import com.tencent.kuikly.compose.animation.core.animateFloat
import com.tencent.kuikly.compose.animation.core.infiniteRepeatable
import com.tencent.kuikly.compose.animation.core.rememberInfiniteTransition
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Shape
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 骨架屏容器：里面摆 [SkeletonBlock] / [SkeletonText] 等占位，浅色下一道光从左到右扫过，深色下整组明暗呼吸。
 * 光带的颜色必须等于背景色（所以只在占位块上看得见），放在非卡片背景上时传 [background]。
 * ```
 * StateView(state, loading = { SkeletonList(count = 5) }) { … }
 * ```
 */
@Composable
fun Skeleton(modifier: Modifier = Modifier, background: Color = AppColors.cardBg, content: @Composable () -> Unit) {
    // 深色半透明渐变叠在深色底上有取整误差，会露出条纹，所以深色不用扫光
    if (AppColors.isDark) {
        val pulse by rememberInfiniteTransition().animateFloat(1f, 0.45f, infiniteRepeatable(tween(SHIMMER_MILLIS / 2), RepeatMode.Reverse))
        Box(modifier) { Box(Modifier.graphicsLayer { alpha = pulse }) { content() } }
        return
    }
    var width by remember { mutableFloatStateOf(0f) }
    // 整组只移动一个视图，比每个占位块各自重绘渐变省
    val shift by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(SHIMMER_MILLIS, easing = LinearEasing)))
    Box(modifier.clip(RoundedCornerShape(0.dp)).onSizeChanged { width = it.width.toFloat() }) {
        content()
        Box(Modifier.matchParentSize()) {
            val clear = background.copy(alpha = 0f)
            Box(
                Modifier.width(BAND_WIDTH).fillMaxHeight().graphicsLayer {
                    val band = BAND_WIDTH.toPx()
                    // 末尾留一段停顿，扫光之间有节奏
                    translationX = -band + (width + band) * (shift * 1.4f).coerceAtMost(1f)
                }.background(Brush.horizontalGradient(listOf(clear, background.copy(alpha = 0.65f), clear))),
            )
        }
    }
}

/** 一个占位块 */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(AppDimens.radiusSmall)) {
    Box(modifier.clip(shape).background(AppColors.disabled.copy(alpha = if (AppColors.isDark) 0.45f else 0.28f)))
}

/** 圆形头像占位 */
@Composable
fun SkeletonAvatar(size: Dp = 44.dp, modifier: Modifier = Modifier) = SkeletonBlock(modifier.size(size), CircleShape)

/** 几行文字占位，最后一行短一截 */
@Composable
fun SkeletonText(modifier: Modifier = Modifier, lines: Int = 2, lineHeight: Dp = 12.dp, lastLineFraction: Float = 0.6f) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(lines) { i ->
            SkeletonBlock(Modifier.fillMaxWidth(if (i == lines - 1 && lines > 1) lastLineFraction else 1f).height(lineHeight), RoundedCornerShape(lineHeight / 2))
        }
    }
}

/** 列表行占位：左图 / 头像 + 右侧两行文字 */
@Composable
fun SkeletonListItem(modifier: Modifier = Modifier, avatar: Boolean = true) {
    Row(modifier.fillMaxWidth().padding(vertical = AppDimens.space3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        if (avatar) SkeletonAvatar() else SkeletonBlock(Modifier.size(72.dp))
        SkeletonText(Modifier.weight(1f), lines = if (avatar) 2 else 3)
    }
}

/** 预置：白底卡片里 [count] 行列表 */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, count: Int = 4, avatar: Boolean = true) {
    Skeleton(modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
        Column(Modifier.padding(horizontal = AppDimens.space4, vertical = AppDimens.space1)) { repeat(count) { SkeletonListItem(avatar = avatar) } }
    }
}

/** 预置：图文卡片（大图 + 标题 + 作者行） */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier, imageRatio: Float = 16f / 9f) {
    Skeleton(modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
        Column(Modifier.padding(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(imageRatio), RoundedCornerShape(AppDimens.radiusBlock))
            SkeletonText(lines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                SkeletonAvatar(24.dp)
                SkeletonBlock(Modifier.size(80.dp, 10.dp))
            }
        }
    }
}

private const val SHIMMER_MILLIS = 1500
private val BAND_WIDTH = 160.dp
