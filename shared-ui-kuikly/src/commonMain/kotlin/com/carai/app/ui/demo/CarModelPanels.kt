package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.domain.vehicle.livery.CarModel
import com.carai.app.domain.vehicle.livery.LiveryDesign
import com.carai.app.domain.vehicle.livery.LiveryEditState
import com.carai.app.domain.vehicle.livery.LiveryEditor
import com.carai.app.domain.vehicle.livery.LiveryLayer
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.AppSpinner
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.media.Scene3DState
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

internal class CarPaintColor(val name: String, val hex: String) {
    val color: Color get() = Color(0xFF000000 or hex.drop(1).toLong(16))
}

internal val CarPaints = listOf(
    CarPaintColor("极光蓝", "#1F5FBF"),
    CarPaintColor("冰川白", "#E8EBEE"),
    CarPaintColor("曜石黑", "#14171B"),
    CarPaintColor("落日橙", "#D9541E"),
    CarPaintColor("松林绿", "#1E4D3B"),
)

/** 一个场景：光照资源 + 背景怎么画。「透明」只用影棚的光，车直接显示在页面上 */
internal class CarPlace(val title: String, val environment: String, val background: String)

internal val CarPlaces = listOf(
    CarPlace("影棚", "scene3d/env/studio", "skybox"),
    CarPlace("公路", "scene3d/env/road", "skybox"),
    CarPlace("夜景", "scene3d/env/night", "skybox"),
    CarPlace("纯色", "scene3d/env/studio", "#1B2430"),
    CarPlace("透明", "scene3d/env/studio", "transparent"),
)

private val partNames = listOf("door_l" to "左车门", "door_r" to "右车门", "hood" to "引擎盖", "trunk" to "尾盖")
private val panelNames = listOf(
    "door_l" to "左车门", "side_l" to "左侧整面", "door_r" to "右车门", "side_r" to "右侧整面",
    "hood" to "引擎盖", "roof" to "车顶", "trunk" to "尾盖", "rear" to "车尾",
)

/** 能贴到车上的图片。[scale] 是刚贴上去的大小，1 = 盖满整个面 */
private class Sticker(val name: String, val image: String, val scale: Float)

private val patterns = listOf(
    Sticker("双条纹", CarPatterns.STRIPES, 1f),
    Sticker("数字", CarPatterns.NUMBER, 0.5f),
    Sticker("闪电", CarPatterns.BOLT, 0.5f),
    Sticker("棋盘格", CarPatterns.CHECKER, 1f),
)

/** 贴在车上的状态标签：点一下开或关。转动时淡出，停下后在新位置出现 */
@Composable
internal fun CarLabels(scene: Scene3DState, open: Set<String>, busy: Set<String>, onToggle: (String) -> Unit) {
    val alpha by animateFloatAsState(if (scene.moving) 0f else 1f, tween(AppMotion.FAST))
    val shown = partNames.mapNotNull { (id, name) -> scene.anchors[id]?.takeIf { it.visible }?.let { Triple(id, name, it) } }
    Layout(
        content = {
            shown.forEach { (id, name, _) ->
                val opened = id in open
                Row(
                    Modifier.alpha(alpha).shadow(4.dp, CircleShape).clip(CircleShape).background(if (opened) AppColors.brand else AppColors.floatBg)
                        .throttleClick(enabled = id !in busy) { if (!scene.moving) onToggle(id) }
                        .height(36.dp).padding(horizontal = 12.dp),
                    Arrangement.spacedBy(6.dp),
                    Alignment.CenterVertically,
                ) {
                    val tint = if (opened) AppColors.textOnBrand else AppColors.textPrimary
                    if (id in busy) AppSpinner(size = 14.dp, color = tint)
                    Text(if (opened) "$name 开着 · 关闭" else "$name 已关 · 打开", style = TextStyle(fontSize = AppFonts.caption, color = tint), maxLines = 1)
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val items = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            items.forEachIndexed { i, item ->
                val at = shown[i].third
                // 靠边时往里收，不超出画面
                item.place(
                    (at.x.dp.roundToPx() - item.width / 2).coerceIn(0, (constraints.maxWidth - item.width).coerceAtLeast(0)),
                    (at.y.dp.roundToPx() - item.height / 2).coerceIn(0, (constraints.maxHeight - item.height).coerceAtLeast(0)),
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))

@Composable
internal fun StatusPanel(model: CarModel?, open: Set<String>) {
    val names = partNames.filter { it.first in open }.joinToString("、") { it.second }
    Text(if (names.isEmpty()) "车门都关好了" else "$names 开着", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
    Hint("单指转动，双指缩放。点车上的标签打开或关闭，执行过程是模拟的，不会向车辆发指令。")
    if (model != null) Hint("这台车有 ${model.parts.size} 个能开合的部件、${model.panels.size} 个能涂装的面。")
    Text("示例车模 Car Concept © Eric Chadwick / Darmstadt Graphics Group，CC BY 4.0，有改动", style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textHint))
}

@Composable
internal fun ScenePanel(selected: Int, onSelect: (Int) -> Unit) {
    ChipGroup(CarPlaces.map { it.title }, setOf(selected), { it.firstOrNull()?.let(onSelect) })
    Hint("换场景时，车漆上的反光和整体明暗会跟着变。")
}

/** @param onDrop 松手处在 3D 画面里的位置（dp） */
@Composable
internal fun LiveryPanel(
    state: LiveryEditState,
    editor: LiveryEditor,
    drag: LiveryDrag,
    onAdd: (image: String, scale: Float) -> Unit,
    onPick: () -> Unit,
    onDrop: (image: String, scale: Float, x: Float, y: Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        CarPaints.forEach { paint ->
            val on = paint.hex == state.design.color
            Box(
                Modifier.size(32.dp).border(2.dp, if (on) AppColors.brand else Color.Transparent, CircleShape)
                    .throttleClick { editor.paint(paint.hex) }.a11y("车身颜色 ${paint.name}", selected = on),
                Alignment.Center,
            ) { Box(Modifier.size(24.dp).clip(CircleShape).background(paint.color).border(1.dp, AppColors.divider, CircleShape)) }
        }
        Spacer(Modifier.weight(1f))
        if (state.layer != null) AppIconButton(AppIcons.DELETE, "删除这张图片") { editor.remove() }
        AppIconButton(AppIcons.UNDO, "撤销", enabled = state.canUndo) { editor.undo() }
    }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(panelNames, key = { it.first }) { (id, name) -> Chip(name, id == state.panel) { editor.select(id) } }
    }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "pick") {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(AppColors.subtleBg).throttleClick(onClick = onPick).a11y("从相册选图片"), Alignment.Center) {
                AppIcon(AppIcons.ADD, size = 22.dp, tint = AppColors.textSecondary)
            }
        }
        val photos = drag.photos.asReversed().mapIndexed { i, path -> Sticker("照片 ${i + 1}", path, 1f) }
        items(photos + patterns, key = { it.image }) { s ->
            Box(
                drag.source(s.image) { x, y -> onDrop(s.image, s.scale, x, y) }.size(56.dp).clip(RoundedCornerShape(10.dp)).background(AppColors.textHint)
                    .throttleClick { onAdd(s.image, s.scale) }.a11y("贴${s.name}"),
            ) { AppImage(s.image, Modifier.fillMaxSize(), placeholder = Color.Transparent, fadeIn = false) }
        }
    }
    val layer = state.layer
    if (layer == null) Hint("点图片贴到选中的面上，或者按住图片往上拖到车身上。也可以直接点车身选面。") else LayerSliders(layer, editor)
}

@Composable
private fun LayerSliders(layer: LiveryLayer, editor: LiveryEditor) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
        Adjust("左右", layer.x, 0f..1f, editor, Modifier.weight(1f)) { v -> copy(x = v) }
        Adjust("上下", layer.y, 0f..1f, editor, Modifier.weight(1f)) { v -> copy(y = v) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
        Adjust("大小", layer.scale, LiveryDesign.MIN_SCALE..LiveryDesign.MAX_SCALE, editor, Modifier.weight(1f)) { v -> copy(scale = v) }
        Adjust("角度 ${layer.rotation.roundToInt()}°", layer.rotation, 0f..359f, editor, Modifier.weight(1f)) { v -> copy(rotation = v) }
    }
}

@Composable
private fun Adjust(name: String, value: Float, range: ClosedFloatingPointRange<Float>, editor: LiveryEditor, modifier: Modifier, change: LiveryLayer.(Float) -> LiveryLayer) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(56.dp), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary), maxLines = 1)
        AppSlider(value, { v -> editor.edit { it.change(v) } }, Modifier.weight(1f).a11y(name), range = range, onValueChangeFinished = editor::commit)
    }
}
