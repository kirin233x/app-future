package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.itemsIndexed
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.material3.ModalBottomSheet
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

/**
 * 滚轮选择器（日期 / 城市 / 任意单列选择的基础）。停止滚动后自动吸附到最近一项并回调 [onSelected]。
 * 外部改变 [selectedIndex]（例如月份变化导致天数变少）会自动滚到对应位置。
 */
@Composable
fun WheelPicker(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visibleCount: Int = 5,
    itemHeight: Dp = 40.dp,
) {
    val pad = visibleCount / 2
    val safeIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val state = rememberLazyListState(initialFirstVisibleItemIndex = safeIndex)
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }

    // 停止滚动 → 吸附
    LaunchedEffect(state.isScrollInProgress) {
        if (!state.isScrollInProgress && items.isNotEmpty()) {
            val idx = (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0)
                .coerceIn(0, items.size - 1)
            if (state.firstVisibleItemIndex != idx || state.firstVisibleItemScrollOffset != 0) state.animateScrollToItem(idx)
            if (idx != selectedIndex) onSelected(idx)
        }
    }
    // 外部选中项变化 / 数据变化 → 同步位置
    LaunchedEffect(safeIndex, items.size) {
        if (!state.isScrollInProgress && state.firstVisibleItemIndex != safeIndex) state.scrollToItem(safeIndex)
        if (safeIndex != selectedIndex) onSelected(safeIndex)
    }

    Box(modifier.height(itemHeight * visibleCount)) {
        // 选中带
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth().height(itemHeight).background(AppColors.subtleBg),
        )
        LazyColumn(state = state, modifier = Modifier.fillMaxWidth().height(itemHeight * visibleCount)) {
            items(pad) { Box(Modifier.height(itemHeight)) }
            itemsIndexed(items) { i, text ->
                val selected = i == safeIndex
                Box(Modifier.fillMaxWidth().height(itemHeight), contentAlignment = Alignment.Center) {
                    Text(
                        text,
                        style = TextStyle(
                            fontSize = if (selected) AppFonts.subtitle else AppFonts.body,
                            color = if (selected) AppColors.textPrimary else AppColors.textSecondary,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
            items(pad) { Box(Modifier.height(itemHeight)) }
        }
    }
}

/** 底部弹层的通用外壳：标题 + 取消 / 确定 */
@Composable
fun PickerSheet(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    bottomInset: Float = 0f,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(visible = visible, onDismissRequest = onDismiss, containerColor = AppColors.cardBg) {
        Column(Modifier.fillMaxWidth().padding(bottom = bottomInset.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("取消", Modifier.clickable { onDismiss() }.padding(horizontal = 16.dp),
                    style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary))
                Text(title, Modifier.weight(1f),
                    style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
                Text("确定", Modifier.clickable { onConfirm() }.padding(horizontal = 16.dp),
                    style = TextStyle(fontSize = AppFonts.body, color = AppColors.brand, fontWeight = FontWeight.Medium))
            }
            AppDivider()
            content()
        }
    }
}

internal fun isLeapYear(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

internal fun daysInMonth(y: Int, m: Int) = when (m) {
    2 -> if (isLeapYear(y)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

/**
 * 日期选择（年 / 月 / 日三列滚轮，底部弹出）。
 * ```
 * var show by remember { mutableStateOf(false) }
 * DatePickerSheet(show, initial = date, onDismiss = { show = false }) { date = it; show = false }
 * ```
 */
@Composable
fun DatePickerSheet(
    visible: Boolean,
    initial: LocalDate,
    onDismiss: () -> Unit,
    title: String = "选择日期",
    min: LocalDate = LocalDate(1950, 1, 1),
    max: LocalDate = LocalDate(2050, 12, 31),
    bottomInset: Float = 0f,
    onConfirm: (LocalDate) -> Unit,
) {
    var year by remember(visible) { mutableStateOf(initial.year) }
    var month by remember(visible) { mutableStateOf(initial.monthNumber) }
    var day by remember(visible) { mutableStateOf(initial.dayOfMonth) }

    val years = (min.year..max.year).toList()
    val monthRange = (if (year == min.year) min.monthNumber else 1)..(if (year == max.year) max.monthNumber else 12)
    month = month.coerceIn(monthRange)
    val dayStart = if (year == min.year && month == min.monthNumber) min.dayOfMonth else 1
    val dayEnd = if (year == max.year && month == max.monthNumber) max.dayOfMonth else daysInMonth(year, month)
    day = day.coerceIn(dayStart, dayEnd)
    val months = monthRange.toList()
    val days = (dayStart..dayEnd).toList()

    PickerSheet(visible, title, onDismiss, { onConfirm(LocalDate(year, month, day)) }, bottomInset) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            WheelPicker(years.map { "${it}年" }, years.indexOf(year), { year = years[it] }, Modifier.weight(1.2f))
            WheelPicker(months.map { "${it}月" }, months.indexOf(month), { month = months[it] }, Modifier.weight(1f))
            WheelPicker(days.map { "${it}日" }, days.indexOf(day), { day = days[it] }, Modifier.weight(1f))
        }
    }
}

/**
 * 城市选择（省 / 市 / [levels]=3 时含区县），数据源可替换（默认内置省市数据）。
 * 回调选中路径，如 [广东省, 深圳市, 南山区]。
 */
@Composable
fun CityPickerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String = "选择城市",
    initial: List<String> = emptyList(),
    levels: Int = 2,
    source: RegionDataSource = BuiltinRegions,
    bottomInset: Float = 0f,
    onConfirm: (List<Region>) -> Unit,
) {
    val provinces by produceState(emptyList<Region>(), source) { value = source.provinces() }
    if (provinces.isEmpty()) {
        PickerSheet(visible, title, onDismiss, onDismiss, bottomInset) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                Text("加载中…", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary))
            }
        }
        return
    }
    val initialPath = remember(provinces, visible) { provinces.findPath(initial) }
    var pi by remember(provinces, visible) { mutableStateOf(initialPath.getOrNull(0)?.let { provinces.indexOf(it) } ?: 0) }
    var ci by remember(provinces, visible) { mutableStateOf(initialPath.getOrNull(1)?.let { initialPath[0].children.indexOf(it) } ?: 0) }
    var di by remember(provinces, visible) { mutableStateOf(initialPath.getOrNull(2)?.let { initialPath[1].children.indexOf(it) } ?: 0) }

    val province = provinces[pi.coerceIn(provinces.indices)]
    val cities = province.children
    val city = cities.getOrNull(ci.coerceIn(0, (cities.size - 1).coerceAtLeast(0)))
    val districts = city?.children.orEmpty()
    val district = districts.getOrNull(di.coerceIn(0, (districts.size - 1).coerceAtLeast(0)))

    PickerSheet(visible, title, onDismiss, { onConfirm(listOfNotNull(province, city, if (levels >= 3) district else null)) }, bottomInset) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            WheelPicker(provinces.map { it.name }, pi, { if (it != pi) { pi = it; ci = 0; di = 0 } }, Modifier.weight(1f))
            WheelPicker(cities.map { it.name }, ci, { if (it != ci) { ci = it; di = 0 } }, Modifier.weight(1f))
            if (levels >= 3) {
                WheelPicker(districts.map { it.name }.ifEmpty { listOf("—") }, di, { di = it }, Modifier.weight(1f))
            }
        }
    }
}
