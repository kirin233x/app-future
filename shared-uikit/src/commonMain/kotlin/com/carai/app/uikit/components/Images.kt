package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LocalImagesReleased
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.rememberDecodeSize
import com.carai.app.uikit.util.rememberNativeMotion
import com.carai.app.uikit.util.throttleClick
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
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.isSpecified
import com.tencent.kuikly.compose.extension.setProp
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.ColorFilter
import com.tencent.kuikly.core.base.ColorStop
import com.tencent.kuikly.core.base.Direction
import com.tencent.kuikly.compose.ui.graphics.Shape
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.min

/**
 * 网络 / 本地图片：加载中底色、失败占位、加载完淡入。GIF / 动态 WebP 三端都会自动播放。
 * ```
 * AppImage(url, Modifier.size(80.dp), shape = CircleShape)
 * AppImage(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), retryable = true)
 * ```
 * [url] 支持 http(s)、`file://`（选图返回的本地路径用 [localImageUrl]）、`data:image` base64、assets（ImageUri.commonAssets）。
 * @param contentScale 三端一致的有 Crop（裁剪铺满）、Fit（完整显示）、FillBounds（拉伸）
 * @param placeholder 加载完成前的底色
 * @param indicator 是否显示失败图标；[placeholder] 透明时默认关闭（小头像、叠在别的底图上）
 * @param fallback 没有地址、下载失败或图片损坏时显示它，代替失败图标
 * @param retryable 失败时点击可重试；放在可点击的列表项里不要开，会抢走点击
 * @param fadeIn 淡入；很快就加载好的（命中缓存）不淡入，避免列表回滚时闪烁
 * @param zoom 会放大几倍看；图片按显示大小解码，不说明的话放大会糊
 * @param tint 把整张图染成一种颜色，用于线稿、单色图标
 * @param reveal 0..1 从左往右显示多少，边缘渐隐；1 为整张。由原生图片按像素遮罩，三端一致
 * @param onLoaded 加载成功，回调图片宽高（像素，解码后的，可能比原图小，比例不变）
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
    zoom: Int = 1,
    fallback: (@Composable () -> Unit)? = null,
    tint: Color? = null,
    reveal: Float = 1f,
    onLoaded: ((width: Int, height: Int) -> Unit)? = null,
) {
    val m = (if (shape != null) modifier.clip(shape) else modifier).background(placeholder)
    if (url.isNullOrBlank()) {
        Box(m, contentAlignment = Alignment.Center) { if (fallback != null) fallback() else if (indicator) ImageFallback(AppIcons.IMAGE, null) }
        return
    }
    var ratio by remember(url) { mutableStateOf(0f) }
    // 动图在看不见的 Tab 里也停掉，切回来从缓存重新播放
    if (LocalImagesReleased.current.value || isAnimated(url) && !LocalTabActive.current.value) {
        // 高度由图片撑开的，占住原来的比例，回来时滚动位置不变
        Box(m, propagateMinConstraints = true) { if (ratio > 0f) Box(Modifier.aspectRatio(ratio)) }
        return
    }
    var attempt by remember(url) { mutableStateOf(0) }
    var phase by remember(url, attempt) { mutableStateOf(ImagePhase.LOADING) }
    var instant by remember(url, attempt) { mutableStateOf(false) }
    val shown = phase == ImagePhase.READY || !fadeIn
    val load = rememberImageLoad(url, attempt)
    // Box 传递最小约束：外部没给高度时仍按图片原始比例撑开
    Box(m, propagateMinConstraints = true) {
        // painter 不会重新请求同一个地址，重试靠换 key 重建
        key(url, attempt) {
            val painter = rememberAsyncImagePainter(url, onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Success -> {
                        val s = state.painter.intrinsicSize
                        if (phase != ImagePhase.READY) instant = load.loaded(s)
                        phase = ImagePhase.READY
                        if (s.isSpecified && s.height > 0f) ratio = s.width / s.height
                        if (s.isSpecified) onLoaded?.invoke(s.width.toInt(), s.height.toInt())
                    }
                    is AsyncImagePainter.State.Error -> {
                        load.failed()
                        phase = ImagePhase.FAILED
                    }
                    is AsyncImagePainter.State.Loading -> load.started()
                    else -> Unit
                }
            })
            // 属性不会自己还原：遮过一次的，回到整张时要写一个全不透明的
            var masked by remember { mutableStateOf(reveal < 1f) }
            if (reveal < 1f) masked = true
            val mask = if (masked) revealMask(reveal) else Modifier
            val fade = rememberNativeMotion(!instant && shown)
            Image(painter, contentDescription, rememberDecodeSize(zoom).then(mask).then(fade).graphicsLayer { alpha = if (shown) 1f else MIN_ALPHA }, contentScale = contentScale, colorFilter = tint?.let { ColorFilter.tint(it) })
        }
        if (phase == ImagePhase.FAILED && fallback != null) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { fallback() }
        } else if (indicator && phase == ImagePhase.FAILED) {
            val retry = if (retryable) Modifier.throttleClick { attempt++ } else Modifier
            Box(Modifier.matchParentSize().then(retry)) { ImageFallback(AppIcons.IMAGE, if (retryable) i18n("ui_tap_to_retry") else null) }
        }
    }
}

/** 渐变遮罩：不透明的部分显示图片 */
private fun revealMask(reveal: Float): Modifier {
    val edge = reveal.coerceIn(0f, 1f) * (1f + REVEAL_EDGE)
    val solid = ColorStop(com.tencent.kuikly.core.base.Color.BLACK, (edge - REVEAL_EDGE).coerceIn(0f, 1f))
    val clear = ColorStop(if (reveal >= 1f) com.tencent.kuikly.core.base.Color.BLACK else com.tencent.kuikly.core.base.Color.TRANSPARENT, edge.coerceIn(0f, 1f))
    return Modifier.setProp("maskLinearGradient", "linear-gradient(${Direction.TO_RIGHT.ordinal},$solid,$clear)")
}

/** 渐隐的那一段占图片宽度的多少 */
private const val REVEAL_EDGE = 0.16f

private fun isAnimated(url: String) = url.substringBefore('?').endsWith(".gif", ignoreCase = true)

private enum class ImagePhase { LOADING, READY, FAILED }

// 透明度为 0 时 Kuikly 会跳过绘制，图片也就不会开始加载
internal const val MIN_ALPHA = 0.004f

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
        AppImage(urls[0], modifier.fillMaxWidth(0.7f).aspectRatio(4f / 3f).a11y(i18n("ui_photo")).clickable(enabled = onClick != null, role = Role.Image) { onClick?.invoke(0) }, shape = shape)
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
                            AppImage(items[col], Modifier.fillMaxSize().a11y(i18n("ui_photo_of", index + 1, urls.size)).clickable(enabled = onClick != null, role = Role.Image) { onClick?.invoke(index) }, shape = shape)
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
