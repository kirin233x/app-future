package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Shape
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.window.Dialog
import com.tencent.kuikly.compose.ui.window.DialogProperties

/**
 * 网络 / 本地图片：加载中和失败时显示占位底色（不闪白）。
 * [url] 支持 http(s)、`file://`（如选图返回的本地路径用 `"file://$path"`）、assets（ImageUri.commonAssets）。
 */
@Composable
fun AppImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    shape: Shape? = null,
    placeholder: Color = AppColors.subtleBg,
    contentDescription: String? = null,
) {
    val m = (if (shape != null) modifier.clip(shape) else modifier).background(placeholder)
    if (url.isNullOrBlank()) {
        Box(m)
        return
    }
    Image(rememberAsyncImagePainter(url), contentDescription, m, contentScale = contentScale)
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
    spacing: Dp = 4.dp,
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
                                    Text("+${urls.size - shown.size}", style = TextStyle(fontSize = AppFonts.title, color = Color.White))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 全屏大图预览（左右滑动、点击关闭）。一般通过 `LocalOverlay.current.previewImages(urls, index)` 调起 */
@Composable
fun ImagePreview(urls: List<String>, initialIndex: Int, onDismiss: () -> Unit) {
    val state = rememberPagerState(initialPage = initialIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) { urls.size }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state, Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize().clickable { onDismiss() }, contentAlignment = Alignment.Center) {
                    AppImage(urls[page], Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Fit, placeholder = Color.Transparent)
                }
            }
            if (urls.size > 1) {
                Text(
                    "${state.currentPage + 1} / ${urls.size}",
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                    style = TextStyle(fontSize = AppFonts.body, color = Color.White),
                )
            }
        }
    }
}

/** 预览状态（OverlayController 内部使用） */
internal class PreviewSpec(val urls: List<String>, val index: Int)

/** 页面内自己控制显隐的简单用法 */
@Composable
fun rememberImagePreview(): Pair<(List<String>, Int) -> Unit, @Composable () -> Unit> {
    var spec by remember { mutableStateOf<PreviewSpec?>(null) }
    val open: (List<String>, Int) -> Unit = { urls, i -> spec = PreviewSpec(urls, i) }
    val host: @Composable () -> Unit = { spec?.let { s -> ImagePreview(s.urls, s.index) { spec = null } } }
    return open to host
}
