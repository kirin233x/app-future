package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.ContentScale

/**
 * 还没到手的车：线稿上从车头往车尾上色。[painted] 0 是线稿，1 是完整的车。
 * 两张图要同一个角度、同样大小（宽高比 5:2）
 */
@Composable
internal fun CarSketch(sketchUrl: String, imageUrl: String, painted: Float, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(ART_RATIO)) {
        // 线稿是深色线条，深色外观下染成浅色
        if (painted < 1f && sketchUrl.isNotEmpty()) {
            AppImage(sketchUrl, Modifier.fillMaxSize(), ContentScale.Fit, placeholder = Color.Transparent, tint = AppColors.textBody.takeIf { AppColors.isDark })
        }
        if (painted > 0f && imageUrl.isNotEmpty()) AppImage(imageUrl, Modifier.fillMaxSize(), ContentScale.Fit, placeholder = Color.Transparent, reveal = painted)
    }
}

/** 车图的宽高比 */
internal const val ART_RATIO = 2.5f

/** 服务端给的 `#RRGGBB`；写错了返回 null，用默认颜色 */
internal fun parseColor(hex: String): Color? = hex.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { Color(red = it shr 16 and 255, green = it shr 8 and 255, blue = it and 255) }
