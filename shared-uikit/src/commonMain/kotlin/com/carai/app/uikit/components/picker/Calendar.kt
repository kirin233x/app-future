package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.YearMonth
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** 日历里一天的状态。[linked]：区间两端都选好了，首尾各画半格底色与中间相连 */
private class DayState(val start: Boolean, val end: Boolean, val inside: Boolean, val enabled: Boolean, val today: Boolean, val marked: Boolean, val linked: Boolean = false)

private val DAY_HEIGHT = 48.dp
private val DAY_CIRCLE = 40.dp

/**
 * 内嵌月历，选一天（到店日期、行程记录）。上方可切换月份。
 * `AppCalendar(date, { date = it }, min = today, marks = tripDays)`
 * @param marks 日期下方带小圆点（有行程 / 有活动）
 */
@Composable
fun AppCalendar(
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    min: LocalDate? = null,
    max: LocalDate? = null,
    today: LocalDate = remember { DateTimes.today(clock = Kit.core.clock) },
    marks: Set<LocalDate> = emptySet(),
) {
    var month by remember { mutableStateOf(YearMonth.of(selected ?: today)) }
    val canPrev = min == null || month > YearMonth.of(min)
    val canNext = max == null || month < YearMonth.of(max)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(UiStrings.current.yearMonth(month.year, month.month), Modifier.weight(1f).padding(start = AppDimens.space2), style = textStyle(AppFonts.subtitle, AppColors.textPrimary, FontWeight.Bold))
            AppIconButton(AppIcons.BACK, UiStrings.current.previousMonth, size = ButtonSize.Medium, enabled = canPrev) { month = month.plusMonths(-1) }
            AppIconButton(AppIcons.ARROW_RIGHT, UiStrings.current.nextMonth, size = ButtonSize.Medium, enabled = canNext) { month = month.plusMonths(1) }
        }
        WeekHeader()
        MonthDays(month, onSelect) { d ->
            DayState(d == selected, d == selected, false, (min == null || d >= min) && (max == null || d <= max), d == today, d in marks)
        }
        // 固定按 6 行占位，换月时下方内容不跳动
        repeat(6 - month.weeks().size) { Box(Modifier.height(DAY_HEIGHT)) }
    }
}

/**
 * 日期区间（租车、行程筛选）：月份纵向滚动，先点开始再点结束；点到更早的日期则重新开始。
 * `DateRangePickerSheet(show, onDismiss = { show = false }, min = today, max = in90Days) { from, to -> …; show = false }`
 * @param maxDays 最多选几天（含首尾）
 */
@Composable
fun DateRangePickerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    min: LocalDate,
    max: LocalDate,
    title: String = UiStrings.current.pickDate,
    initial: Pair<LocalDate, LocalDate>? = null,
    maxDays: Int = Int.MAX_VALUE,
    startLabel: String = UiStrings.current.start,
    endLabel: String = UiStrings.current.end,
    today: LocalDate = remember { DateTimes.today(clock = Kit.core.clock) },
    onConfirm: (LocalDate, LocalDate) -> Unit,
) {
    val session = rememberOpenCount(visible)
    var from by remember(session) { mutableStateOf(initial?.first) }
    var to by remember(session) { mutableStateOf(initial?.second) }
    val months = remember(min, max) { YearMonth.range(min, max) }
    val f = from
    val t = to
    PickerSheet(visible, title, onDismiss, { if (f != null && t != null) onConfirm(f, t) }, confirmEnabled = f != null && t != null) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding), verticalAlignment = Alignment.CenterVertically) {
                RangeEnd(startLabel, f, Modifier.weight(1f))
                Text(if (f != null && t != null) UiStrings.current.dayCount(f.daysUntil(t) + 1) else "—", style = textStyle(AppFonts.caption, AppColors.textSecondary))
                RangeEnd(endLabel, t, Modifier.weight(1f))
            }
            Box(Modifier.padding(horizontal = AppDimens.space3).padding(top = AppDimens.space2)) { WeekHeader() }
            AppDivider()
            val list = rememberLazyListState(initialFirstVisibleItemIndex = months.indexOf(YearMonth.of(initial?.first ?: min)).coerceAtLeast(0))
            LazyColumn(Modifier.fillMaxWidth().height(360.dp).padding(horizontal = AppDimens.space3), state = list) {
                items(months, key = { it.year * 12 + it.month }) { m ->
                    Column {
                        Text(UiStrings.current.yearMonth(m.year, m.month), Modifier.padding(start = AppDimens.space2, top = AppDimens.space4, bottom = AppDimens.space2), style = textStyle(AppFonts.body, AppColors.textPrimary, FontWeight.Bold))
                        MonthDays(m, { d ->
                            if (f == null || t != null || d < f) { from = d; to = null } else to = d
                        }) { d ->
                            val tooFar = f != null && t == null && d > f && f.daysUntil(d) >= maxDays
                            DayState(d == f, d == t, f != null && t != null && d > f && d < t, d in min..max && !tooFar, d == today, false, linked = t != null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeEnd(label: String, date: LocalDate?, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = textStyle(AppFonts.tiny, AppColors.textSecondary))
        Text(
            date?.let(UiStrings.current::monthDay) ?: UiStrings.current.choose,
            Modifier.padding(top = 2.dp),
            style = textStyle(AppFonts.body, if (date != null) AppColors.textPrimary else AppColors.textHint, FontWeight.Medium),
        )
    }
}

@Composable
private fun WeekHeader() {
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        UiStrings.current.weekTitles.forEach { Text(it, Modifier.weight(1f), style = textStyle(AppFonts.tiny, AppColors.textSecondary, align = TextAlign.Center)) }
    }
}

@Composable
private fun MonthDays(month: YearMonth, onSelect: (LocalDate) -> Unit, state: (LocalDate) -> DayState) {
    Column(Modifier.fillMaxWidth()) {
        remember(month) { month.weeks() }.forEach { week ->
            Row(Modifier.fillMaxWidth()) { week.forEach { d -> Box(Modifier.weight(1f).height(DAY_HEIGHT)) { if (d != null) DayCell(d, state(d)) { onSelect(d) } } } }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, s: DayState, onClick: () -> Unit) {
    val edge = s.start || s.end
    Box(Modifier.fillMaxSize().plainClick(s.enabled, onClick), contentAlignment = Alignment.Center) {
        // 区间底色：中间整格，首尾各半格，连成一条
        if (s.inside) Box(Modifier.fillMaxWidth().height(DAY_CIRCLE).background(AppColors.brandSoft))
        else if (s.linked && s.start != s.end) {
            Box(Modifier.align(if (s.start) Alignment.CenterEnd else Alignment.CenterStart).fillMaxWidth(0.5f).height(DAY_CIRCLE).background(AppColors.brandSoft))
        }
        if (edge) Box(
            Modifier.size(DAY_CIRCLE).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.brand),
        )
        val color = when {
            edge -> AppColors.textOnBrand
            !s.enabled -> AppColors.textHint.copy(alpha = 0.6f)
            s.today || s.inside -> AppColors.brand
            else -> AppColors.textPrimary
        }
        Text(date.dayOfMonth.toString(), style = textStyle(AppFonts.subtitle, color, if (edge || s.today) FontWeight.Bold else FontWeight.Normal))
        if (s.today && !edge) Text(UiStrings.current.today, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), style = textStyle(9.sp, AppColors.brand))
        else if (s.marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(4.dp).clip(CircleShape).background(if (edge) AppColors.textOnBrand else AppColors.brand))
    }
}
