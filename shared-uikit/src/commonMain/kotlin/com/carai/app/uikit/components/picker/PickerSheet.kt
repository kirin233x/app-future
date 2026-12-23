package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.region.BuiltinRegions
import com.carai.app.core.region.Region
import com.carai.app.core.region.RegionDataSource
import com.carai.app.core.region.findPath
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/** 选择器面板的通用外壳：取消 / 标题 / 确定 + 内容。底部安全区由 [AppBottomSheet] 处理 */
@Composable
fun PickerSheet(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    AppBottomSheet(visible, onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderButton(UiStrings.current.cancel, AppColors.textSecondary, FontWeight.Normal, true, onDismiss)
                Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(AppFonts.subtitle, AppColors.textPrimary, FontWeight.Bold, TextAlign.Center))
                HeaderButton(UiStrings.current.ok, AppColors.brand, FontWeight.Medium, confirmEnabled, onConfirm)
            }
            content()
            Box(Modifier.height(AppDimens.space3))
        }
    }
}

@Composable
private fun HeaderButton(text: String, color: Color, weight: FontWeight, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxHeight().plainClick(enabled, onClick).alpha(if (enabled) 1f else DISABLED_ALPHA).padding(horizontal = AppDimens.pagePadding), contentAlignment = Alignment.Center) {
        Text(text, style = textStyle(AppFonts.body, color, weight))
    }
}

/**
 * 面板第几次打开。用作 `remember` 的 key：每次打开都从初始值开始，而关闭时**不**重置，
 * 否则退场动画期间滚轮会跳回初始值。
 */
@Composable
internal fun rememberOpenCount(visible: Boolean): Int {
    val holder = remember { object { var last = false; var count = 0 } }
    if (visible && !holder.last) holder.count++
    holder.last = visible
    return holder.count
}

/**
 * 文本选择器：单列。
 * `TextPickerSheet(show, listOf("小型车", "SUV"), index, onDismiss = { show = false }, title = "车型") { index = it; show = false }`
 */
@Composable
fun TextPickerSheet(
    visible: Boolean,
    options: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    title: String = UiStrings.current.choose,
    onConfirm: (Int) -> Unit,
) {
    MultiTextPickerSheet(visible, listOf(options), listOf(selectedIndex), onDismiss, title) { onConfirm(it.first()) }
}

/** 文本选择器：多列，各列互不影响（尺码 + 颜色）。列之间有上下级关系用 [CascadePickerSheet] */
@Composable
fun MultiTextPickerSheet(
    visible: Boolean,
    columns: List<List<String>>,
    selected: List<Int>,
    onDismiss: () -> Unit,
    title: String = UiStrings.current.choose,
    onConfirm: (List<Int>) -> Unit,
) {
    var picked by remember(rememberOpenCount(visible)) { mutableStateOf(columns.indices.map { (selected.getOrNull(it) ?: 0).coerceAtLeast(0) }) }
    PickerSheet(visible, title, onDismiss, { onConfirm(picked) }, confirmEnabled = columns.all { it.isNotEmpty() }) {
        WheelRow {
            columns.forEachIndexed { c, items ->
                WheelPicker(items, picked[c], { i -> picked = picked.toMutableList().also { it[c] = i } }, Modifier.weight(1f), highlight = false)
            }
        }
    }
}

/** 联动选择器的一个节点 */
@Immutable
class PickerNode(val label: String, val value: String = label, val children: List<PickerNode> = emptyList())

/**
 * 多列联动（品牌 → 车系 → 年款）。换了上级，下级自动回到第一项。
 * `CascadePickerSheet(show, brands, onDismiss = { show = false }, levels = 2) { path -> model = path.last().value; show = false }`
 * @param initial 初始选中的 value 路径
 */
@Composable
fun CascadePickerSheet(
    visible: Boolean,
    options: List<PickerNode>,
    onDismiss: () -> Unit,
    title: String = UiStrings.current.choose,
    initial: List<String> = emptyList(),
    levels: Int = 2,
    onConfirm: (List<PickerNode>) -> Unit,
) {
    var path by remember(rememberOpenCount(visible), options) { mutableStateOf(initialPath(options, initial, levels)) }
    val columns = columnsOf(options, path, levels)
    PickerSheet(visible, title, onDismiss, { onConfirm(columns.mapIndexedNotNull { i, c -> c.getOrNull(path[i]) }) }, confirmEnabled = options.isNotEmpty()) {
        if (options.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(WHEEL_ITEM * 5), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(AppDimens.iconL), color = AppColors.brand, strokeWidth = 2.dp) }
        } else WheelRow {
            columns.forEachIndexed { level, nodes ->
                WheelPicker(
                    nodes.map { it.label }.ifEmpty { listOf("—") }, path[level],
                    { i -> if (i != path[level]) path = path.mapIndexed { l, old -> if (l < level) old else if (l == level) i else 0 } },
                    Modifier.weight(1f), highlight = false,
                )
            }
        }
    }
}

private fun initialPath(options: List<PickerNode>, values: List<String>, levels: Int): List<Int> {
    var nodes = options
    return List(levels) { l ->
        val i = nodes.indexOfFirst { it.value == values.getOrNull(l) }.coerceAtLeast(0)
        nodes = nodes.getOrNull(i)?.children.orEmpty()
        i
    }
}

private fun columnsOf(options: List<PickerNode>, path: List<Int>, levels: Int): List<List<PickerNode>> {
    var nodes = options
    return List(levels) { l -> nodes.also { nodes = it.getOrNull(path[l])?.children.orEmpty() } }
}

/**
 * 城市选择（省 / 市，[levels] = 3 时含区县），数据源可替换（默认内置省市数据）。回调选中路径，如 [广东省, 深圳市, 南山区]。
 */
@Composable
fun CityPickerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String = UiStrings.current.pickCity,
    initial: List<String> = emptyList(),
    levels: Int = 2,
    source: RegionDataSource = BuiltinRegions,
    onConfirm: (List<Region>) -> Unit,
) {
    val provinces by produceState(emptyList<Region>(), source) { value = source.provinces() }
    val nodes = remember(provinces) { provinces.map { it.toNode() } }
    CascadePickerSheet(visible, nodes, onDismiss, title, initial, levels) { path -> onConfirm(provinces.findPath(path.map { it.value })) }
}

private fun Region.toNode(): PickerNode = PickerNode(name, name, children.map { it.toNode() })
