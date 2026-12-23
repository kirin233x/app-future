package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.window.HingeState
import com.carai.app.core.window.NavPlacement
import com.carai.app.core.window.Posture
import com.carai.app.core.window.WindowInfo
import com.carai.app.core.window.WindowRect
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.TabBarDefaults
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp

private class SampleDevice(val name: String, val window: WindowInfo)

private val devices = listOf(
    SampleDevice("普通手机", WindowInfo.Phone),
    SampleDevice("手机横屏", WindowInfo(852f, 393f)),
    SampleDevice("iPhone Duo 合上", WindowInfo(466f, 678f, HingeState.CLOSED)),
    SampleDevice("iPhone Duo 展开", WindowInfo(890f, 626f, HingeState.OPEN, WindowRect(445f, 0f, 0f, 626f))),
    SampleDevice("Duo 像书一样半开", WindowInfo(890f, 626f, HingeState.HALF_OPEN, WindowRect(433f, 0f, 24f, 626f))),
    SampleDevice("小折叠立在桌上", WindowInfo(393f, 900f, HingeState.HALF_OPEN, WindowRect(0f, 440f, 393f, 20f))),
    SampleDevice("书本式折叠屏", WindowInfo(700f, 800f, HingeState.OPEN)),
    SampleDevice("平板", WindowInfo(1280f, 800f)),
)

@Composable
internal fun AdaptiveDemo() {
    var index by remember { mutableIntStateOf(3) }
    DemoSection("当前设备") { WindowFacts(LocalWindowInfo.current) }
    DemoSection("模拟设备") {
        ChipGroup(devices.map { it.name }, setOf(index), { index = it.first() })
        val device = devices[index]
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = AppDimens.space3), contentAlignment = Alignment.Center) {
            Schematic(device.window, minOf(maxWidth.value / device.window.widthDp, 260f / device.window.heightDp))
        }
        WindowFacts(device.window)
    }
}

@Composable
private fun WindowFacts(w: WindowInfo) {
    InfoRow("窗口", "${w.widthDp.toInt()} × ${w.heightDp.toInt()} dp · ${w.widthClass} / ${w.heightClass}")
    InfoRow("铰链", when (w.hinge) { HingeState.NONE -> "不可折叠"; HingeState.CLOSED -> "合上"; HingeState.HALF_OPEN -> "半开"; HingeState.OPEN -> "展开" })
    InfoRow("姿态", when (w.posture) { Posture.FLAT -> "平放"; Posture.TABLETOP -> "桌面（上画面、下操作）"; Posture.BOOK -> "书本（左右分栏）" })
    InfoRow("主导航", if (w.navPlacement == NavPlacement.RAIL) "侧边" else "底部")
    val pane = if (w.navPlacement == NavPlacement.RAIL) w.inset(left = TabBarDefaults.railWidth.value) else w
    InfoRow("列表 + 详情", if (pane.canSplit) "并排" else "单栏")
}

/** 按比例画出这台设备上的主页布局，用的是和真实页面相同的判断 */
@Composable
private fun Schematic(w: WindowInfo, scale: Float) {
    val nav = AppColors.brand.copy(alpha = 0.55f)
    val list = AppColors.brand.copy(alpha = 0.22f)
    val detail = AppColors.success.copy(alpha = 0.25f)

    @Composable
    fun block(x: Float, y: Float, width: Float, height: Float, color: Color) {
        val gap = 8f
        Box(Modifier.offset(((x + gap) * scale).dp, ((y + gap) * scale).dp).size(((width - gap * 2) * scale).dp, ((height - gap * 2) * scale).dp).background(color, RoundedCornerShape(4.dp)))
    }
    Box(Modifier.size((w.widthDp * scale).dp, (w.heightDp * scale).dp).clip(RoundedCornerShape(12.dp)).background(AppColors.pageBg).border(1.dp, AppColors.divider, RoundedCornerShape(12.dp))) {
        val rail = if (w.navPlacement == NavPlacement.RAIL) TabBarDefaults.railWidth.value else 0f
        val bottom = if (rail == 0f) 72f else 0f
        val pane = w.inset(left = rail)
        when {
            w.posture == Posture.TABLETOP -> {
                val (at, gap) = w.foldAt()
                block(0f, 0f, w.widthDp, at, detail)
                block(0f, at + gap, w.widthDp, w.heightDp - at - gap, list)
            }
            pane.canSplit -> {
                val (at, gap) = pane.splitAt(0.46f)
                block(rail, 0f, at, w.heightDp, list)
                block(rail + at + gap, 0f, pane.widthDp - at - gap, w.heightDp, detail)
            }
            else -> block(rail, 0f, pane.widthDp, w.heightDp - bottom, list)
        }
        if (w.posture != Posture.TABLETOP) {
            if (rail > 0f) block(0f, 0f, rail, w.heightDp, nav) else block(0f, w.heightDp - bottom, w.widthDp, bottom, nav)
        }
        w.crease?.let { c ->
            Box(Modifier.offset((c.x * scale).dp, (c.y * scale).dp).size((c.width * scale).coerceAtLeast(1f).dp, (c.height * scale).coerceAtLeast(1f).dp).background(AppColors.danger.copy(alpha = 0.5f)))
        }
    }
}
