package com.carai.app.uikit.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.carai.app.core.window.HingeState
import com.carai.app.core.window.WindowInfo
import com.carai.app.core.window.WindowRect
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.HingeStatus
import com.tencent.kuikly.core.pager.PageData
import com.tencent.kuikly.core.pager.ReservedRegionKind

/**
 * 当前可用的窗口，折叠 / 展开 / 旋转 / 分屏时自动更新并触发重组。BasePage 提供整页的值；
 * TabScaffold 显示侧边导航时，给内容区的是扣掉导航后的值，所以页面里直接用就对。
 * ```
 * if (LocalWindowInfo.current.canSplit) 双栏() else 单栏()
 * ```
 */
val LocalWindowInfo = compositionLocalOf { WindowInfo.Phone }

/** 内容限宽居中的边距，宽屏上文字行不会过长。用作 LazyColumn 的 contentPadding，这样边缘空白处也能滑动 */
@Composable
fun readablePadding(maxWidth: Dp = ReadableWidth, horizontal: Dp = 16.dp, top: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues {
    val side = LocalWindowInfo.current.sidePadding(maxWidth.value, horizontal.value).dp
    return PaddingValues(start = side, end = side, top = top, bottom = bottom)
}

/** 单列内容（设置、表单、详情）在宽屏上的最大宽度 */
val ReadableWidth = 640.dp

/** 底部面板、提示条在宽屏上的最大宽度 */
val FloatingMaxWidth = 560.dp

/** 由宿主上报的折叠状态（Android：Kuikly 只提供 iOS / 鸿蒙的铰链数据；鸿蒙：Kuikly 不提供折痕位置） */
internal class HostFold(val state: HingeState, val crease: WindowRect?) {
    companion object {
        /** 事件名，数据 {state: none|closed|half|open, x, y, width, height}（dp，没有折痕位置时宽高都为 0） */
        const val EVENT = "caraiFoldChanged"

        fun parse(data: JSONObject): HostFold {
            val state = when (data.optString("state")) {
                "closed" -> HingeState.CLOSED
                "half" -> HingeState.HALF_OPEN
                "open" -> HingeState.OPEN
                else -> HingeState.NONE
            }
            fun f(key: String) = data.optDouble(key, 0.0).toFloat()
            val r = WindowRect(f("x"), f("y"), f("width"), f("height"))
            return HostFold(state, r.takeIf { it.width > 0f || it.height > 0f })
        }
    }
}

/** 页面数据 + 宿主上报 → [WindowInfo] */
internal fun PageData.toWindowInfo(host: HostFold?): WindowInfo {
    val regions = reservedRegions
    fun rect(kind: ReservedRegionKind) = regions.filter { it.kind == kind }.map { WindowRect(it.x, it.y, it.width, it.height) }
    val hinge = when (hingeStatus) {
        HingeStatus.CLOSED -> HingeState.CLOSED
        HingeStatus.PARTIALLY_OPEN -> HingeState.HALF_OPEN
        HingeStatus.FULLY_OPEN -> HingeState.OPEN
        else -> host?.state ?: HingeState.NONE
    }
    return WindowInfo(
        widthDp = pageViewWidth, heightDp = pageViewHeight, hinge = hinge,
        crease = rect(ReservedRegionKind.DIVISION).firstOrNull() ?: host?.crease,
        occlusions = regions.filter { it.active && it.kind == ReservedRegionKind.OCCLUSION }.map { WindowRect(it.x, it.y, it.width, it.height) },
    )
}
