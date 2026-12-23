package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.RepeatMode
import com.tencent.kuikly.compose.animation.core.animateFloat
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.infiniteRepeatable
import com.tencent.kuikly.compose.animation.core.rememberInfiniteTransition
import com.tencent.kuikly.compose.animation.core.snap
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.coil3.AsyncImagePainter
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.isSpecified
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Shape
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.min
import kotlin.time.TimeSource

/**
 * 网络 / 本地图片：加载中骨架、失败占位、加载完淡入。GIF / 动态 WebP 三端都会自动播放。
 * ```
 * AppImage(url, Modifier.size(80.dp), shape = CircleShape)
 * AppImage(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), retryable = true)
 * ```
 * [url] 支持 http(s)、`file://`（选图返回的本地路径用 [localImageUrl]）、`data:image` base64、assets（ImageUri.commonAssets）。
 * @param contentScale 三端一致的有 Crop（裁剪铺满）、Fit（完整显示）、FillBounds（拉伸）
 * @param placeholder 加载完成前的底色
 * @param indicator 是否显示骨架和失败图标；[placeholder] 透明时默认关闭（小头像、叠在别的底图上）
 * @param retryable 失败时点击可重试；放在可点击的列表项里不要开，会抢走点击
 * @param fadeIn 淡入；很快就加载好的（命中缓存）不淡入，避免列表回滚时闪烁
 * @param onLoaded 加载成功，回调图片原始像素宽高
 */
@Composable
fun AppImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    shape: Shape? = null,
    placeholder: Color = AppColors.subtleBg,
    contentDescription: String? = null,
    indicator: Boolean = placeholder != Color.Transparent,
    retryable: Boolean = false,
    fadeIn: Boolean = true,
    onLoaded: ((width: Int, height: Int) -> Unit)? = null,
) {
    val m = (if (shape != null) modifier.clip(shape) else modifier).background(placeholder)
    if (url.isNullOrBlank()) {
        Box(m) { if (indicator) ImageFallback(AppIcons.IMAGE, null) }
        return
    }
    var attempt by remember(url) { mutableStateOf(0) }
    var phase by remember(url, attempt) { mutableStateOf(ImagePhase.LOADING) }
    val started = remember(url, attempt) { TimeSource.Monotonic.markNow() }
    var instant by remember(url, attempt) { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        if (phase == ImagePhase.READY || !fadeIn) 1f else MIN_ALPHA,
        if (instant) snap() else tween(AppMotion.NORMAL, easing = AppMotion.enter),
    )
    // Box 传递最小约束：外部没给高度时仍按图片原始比例撑开
    Box(m, propagateMinConstraints = true) {
        // painter 不会重新请求同一个地址，重试靠换 key 重建
        key(url, attempt) {
            val painter = rememberAsyncImagePainter(url, onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> {
                        if (phase != ImagePhase.READY) instant = started.elapsedNow().inWholeMilliseconds < INSTANT_MS
                        phase = ImagePhase.READY
                        val s = state.painter.intrinsicSize
                        if (s.isSpecified) onLoaded?.invoke(s.width.toInt(), s.height.toInt())
                    }
                    is AsyncImagePainter.State.Error -> phase = ImagePhase.FAILED
                    else -> Unit
                }
            })
            Image(painter, contentDescription, Modifier.graphicsLayer { this.alpha = alpha }, contentScale = contentScale)
        }
        if (indicator && phase == ImagePhase.LOADING) ImageShimmer(Modifier.matchParentSize())
        if (indicator && phase == ImagePhase.FAILED) {
            val retry = if (retryable) Modifier.throttleClick { attempt++ } else Modifier
            Box(Modifier.matchParentSize().then(retry)) { ImageFallback(AppIcons.IMAGE, if (retryable) "点击重试" else null) }
        }
    }
}

private enum class ImagePhase { LOADING, READY, FAILED }

private const val INSTANT_MS = 80

// 透明度为 0 时 Kuikly 会跳过绘制，图片也就不会开始加载
internal const val MIN_ALPHA = 0.004f

/** 骨架呼吸动画：只改透明度，列表里多张同时加载也不掉帧 */
@Composable
private fun ImageShimmer(modifier: Modifier) {
    val t = rememberInfiniteTransition()
    val a by t.animateFloat(0.25f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    Box(modifier.graphicsLayer { alpha = a }.background(AppColors.divider))
}

/** 图标随可用空间缩放；格子太小时不显示文字 */
@Composable
private fun ImageFallback(icon: IconData, hint: String?) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value)
        val iconSize = when {
            side < 40 -> AppDimens.iconS
            side < 72 -> AppDimens.iconL
            else -> 32.dp
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            AppIcon(icon, size = iconSize, tint = AppColors.disabled)
            if (hint != null && side >= 72) Text(hint, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
        }
    }
}

/** 本地文件路径转成图片 url */
fun localImageUrl(path: String): String = if (path.startsWith("file://") || path.startsWith("http")) path else "file://$path"

/** 圆形头像：无图时显示名字首字 */
@Composable
fun Avatar(url: String?, name: String = "", size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(AppColors.brandSoft), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank()) {
            Text(name.take(1).ifEmpty { "?" }, style = TextStyle(fontSize = AppFonts.body, color = AppColors.brand, fontWeight = FontWeight.Bold))
        } else {
            AppImage(url, Modifier.fillMaxSize(), placeholder = Color.Transparent)
        }
    }
}

/**
 * 九宫格图片（帖子 / 评价）：1 张按 4:3 大图，2 / 4 张两列，其余三列；超过 [maxCount] 张在最后一格显示「+N」。
 * 点击回调下标，通常接 `overlay.previewImages(urls, index)`。
 */
@Composable
fun ImageGrid(
    urls: List<String>,
    modifier: Modifier = Modifier,
    maxCount: Int = 9,
    spacing: Dp = AppDimens.space1,
    onClick: ((index: Int) -> Unit)? = null,
) {
    if (urls.isEmpty()) return
    val shape = RoundedCornerShape(AppDimens.radiusSmall)
    if (urls.size == 1) {
        AppImage(urls[0], modifier.fillMaxWidth(0.7f).aspectRatio(4f / 3f).clickable(enabled = onClick != null) { onClick?.invoke(0) }, shape = shape)
        return
    }
    val shown = urls.take(maxCount)
    val columns = if (shown.size == 2 || shown.size == 4) 2 else 3
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        shown.chunked(columns).forEachIndexed { row, items ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                for (col in 0 until columns) {
                    val index = row * columns + col
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (col < items.size) {
                            AppImage(items[col], Modifier.fillMaxSize().clickable(enabled = onClick != null) { onClick?.invoke(index) }, shape = shape)
                            if (index == shown.lastIndex && urls.size > shown.size) {
                                Box(Modifier.fillMaxSize().clip(shape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                                    Text("+${urls.size - shown.size}", style = TextStyle(fontSize = AppFonts.title, color = Color.White, fontWeight = FontWeight.Medium))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
