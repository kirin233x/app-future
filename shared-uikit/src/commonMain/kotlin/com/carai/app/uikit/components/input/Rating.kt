package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.Formats
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.foundation.gestures.detectHorizontalDragGestures
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.wrapContentSize
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.unit.Dp
import kotlin.math.ceil

/**
 * 评分。[onRate] 为 null 时只读（可显示任意小数，如 4.3）；可编辑时支持点按和横向滑动。
 * ```
 * RatingBar(4.6f)                                               // 展示
 * RatingBar(score, onRate = { score = it }, allowHalf = true)   // 打分
 * ```
 */
@Composable
fun RatingBar(
    rating: Float,
    modifier: Modifier = Modifier,
    max: Int = 5,
    size: Dp = AppDimens.iconM,
    spacing: Dp = AppDimens.space1,
    allowHalf: Boolean = false,
    onRate: ((Float) -> Unit)? = null,
) {
    val report by rememberUpdatedState(onRate)
    fun valueAt(x: Float, width: Int): Float {
        val raw = x / width * max
        val unit = if (allowHalf) 0.5f else 1f
        return (ceil(raw / unit) * unit).coerceIn(unit, max.toFloat())
    }
    val gestures = if (onRate == null) Modifier else Modifier
        .pointerInput(max, allowHalf) { detectTapGestures { report?.invoke(valueAt(it.x, this.size.width)) } }
        .pointerInput(max, allowHalf) {
            detectHorizontalDragGestures { change, _ -> change.consume(); report?.invoke(valueAt(change.position.x, this.size.width)) }
        }
    Row(modifier.a11y(i18n("ui_rating", Formats.number(rating.toDouble(), 1), max)).then(gestures), horizontalArrangement = Arrangement.spacedBy(spacing)) {
        for (i in 0 until max) Star((rating - i).coerceIn(0f, 1f), size)
    }
}

/** 底层灰星 + 上层按比例裁剪的黄星 */
@Composable
private fun Star(fraction: Float, size: Dp) {
    Box(Modifier.size(size)) {
        AppIcon(AppIcons.STAR, size = size, tint = AppColors.track, filled = true)
        if (fraction > 0f) Box(Modifier.width(size * fraction).height(size).clipToBounds()) {
            AppIcon(AppIcons.STAR, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true), size = size, tint = StarColor, filled = true)
        }
    }
}

/** 星星固定用金黄色：主题里的 warning 偏橙，大面积排开显脏 */
private val StarColor = Color(0xFFFFB300)
