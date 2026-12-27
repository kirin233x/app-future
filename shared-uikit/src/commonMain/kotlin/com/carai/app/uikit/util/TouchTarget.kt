package com.carai.app.uikit.util

import androidx.compose.runtime.remember
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.composed
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.unit.IntSize

/**
 * 看起来很小的控件，点在它周围也算点中：范围扩到 [AppDimens.touchTarget]，大小和位置都不变。
 * 官方 Compose 会自动扩大，Kuikly 2.32.0 不会（`KNode` 没有把 `LocalViewConfiguration` 传给节点）。
 * ```
 * Modifier.touchTarget { throttleClick(onClick = onLike) }.padding(…)
 * ```
 * 几个小控件挨得很近时不要用：扩大的部分会重叠，点到的是后画的那个。
 */
fun Modifier.touchTarget(click: Modifier.() -> Modifier): Modifier = composed {
    val size = remember { ContentSize() }
    layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val shown = size.value
        layout(shown.width, shown.height) { p.place((shown.width - p.width) / 2, (shown.height - p.height) / 2) }
    }.click().layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        size.value = IntSize(p.width, p.height)
        val min = AppDimens.touchTarget.roundToPx()
        val width = maxOf(p.width, min)
        val height = maxOf(p.height, min)
        layout(width, height) { p.place((width - p.width) / 2, (height - p.height) / 2) }
    }
}

/** 里层量出来的大小，外层按它排版。每次测量都是里层先量完，不用做成状态 */
private class ContentSize { var value = IntSize.Zero }
