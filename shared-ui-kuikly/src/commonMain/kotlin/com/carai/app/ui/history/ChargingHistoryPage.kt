package com.carai.app.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.charging.ChargePlace
import com.carai.app.domain.charging.ChargingMonth
import com.carai.app.domain.charging.ChargingPrices
import com.carai.app.domain.charging.ChargingRecord
import com.carai.app.domain.charging.YearMonth
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.graphics.BarChart
import com.carai.app.uikit.components.graphics.ChartSeries
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** 充电统计：按月看电量、花费、和油车比省了多少，以及每次充电 */
@Page(Pages.CHARGING_HISTORY)
internal class ChargingHistoryPage : AppPage() {
    @Composable
    override fun Content() {
        val now = remember { YearMonth.of(DateTimes.today(clock = graph.clock)) }
        var month by remember { mutableStateOf(now) }
        val data = rememberResource(month) { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.chargingHistoryRepository.month(it.vin, month) } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("充电统计", topInset)
            Row(Modifier.fillMaxWidth().background(AppColors.cardBg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                AppIconButton(AppIcons.BACK, "上个月") { month = month.plus(-1) }
                TitleText(month.title)
                AppIconButton(AppIcons.ARROW_RIGHT, "下个月", enabled = month < now) { month = month.plus(1) }
            }
            Box(Modifier.weight(1f)) {
                StateView(data.loadState, onRetry = data::reload) { data.value?.let { MonthView(month, it) { data.reload() } } }
            }
        }
    }

    @Composable
    private fun MonthView(month: YearMonth, m: ChargingMonth, onPricesChanged: () -> Unit) {
        if (m.records.isEmpty()) {
            EmptyView("这个月没有充电记录", icon = AppIcons.CHARGE)
            return
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "total") {
                AppCard {
                    StatisticRow(3) { i ->
                        val size = AppFonts.title * 1.1f
                        when (i) {
                            0 -> Statistic("充电量", m.energyKwh, unit = "度", decimals = 1, size = size, align = Alignment.CenterHorizontally)
                            1 -> Statistic("花费", m.costCents / 100.0, unit = "元", decimals = 2, size = size, align = Alignment.CenterHorizontally)
                            else -> Statistic("次数", m.records.size.toDouble(), unit = "次", size = size, align = Alignment.CenterHorizontally)
                        }
                    }
                }
            }
            item(key = "saved") { SavedCard(m, onPricesChanged) }
            item(key = "chart") {
                AppCard("每天充电", subtitle = "单位：度") {
                    val byDay = remember(m) { m.records.groupBy { dayOf(it) } }
                    fun series(place: ChargePlace) = ChartSeries(place.label, (1..month.days).map { d -> byDay[d].orEmpty().filter { it.place == place }.sumOf { it.energyKwh }.oneDecimal() })
                    BarChart((1..month.days).map { "$it" }, ChargePlace.entries.map { series(it) }, stacked = true, unit = " 度")
                }
            }
            items(m.records, key = { it.id }) { RecordCard(it) }
        }
    }

    /** 省了多少是估算，算法和用到的价格都写出来，用户可以改 */
    @Composable
    private fun SavedCard(m: ChargingMonth, onChanged: () -> Unit) {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val p = m.prices
        fun edit() = scope.launch {
            val fields = listOf("家里电价" to "${yuan(p.homeCentsPerKwh)} 元 / 度", "油价" to "${yuan(p.fuelCentsPerLiter)} 元 / 升", "对比的油车油耗" to "${Formats.trimZero(p.fuelLitersPer100Km.toString())} 升 / 百公里")
            val i = overlay.actionSheet(fields.map { (t, v) -> SheetAction(t, description = v) }, "修改价格") ?: return@launch
            fun with(text: String): ChargingPrices? = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }?.let { n ->
                when (i) {
                    0 -> p.copy(homeCentsPerKwh = (n * 100).roundToLong())
                    1 -> p.copy(fuelCentsPerLiter = (n * 100).roundToLong())
                    else -> p.copy(fuelLitersPer100Km = n)
                }
            }
            val initial = when (i) { 0 -> yuan(p.homeCentsPerKwh); 1 -> yuan(p.fuelCentsPerLiter); else -> Formats.trimZero(p.fuelLitersPer100Km.toString()) }
            val text = overlay.prompt(PromptSpec(fields[i].first, initial = initial, maxLength = 6, validate = { t -> with(t).let { if (it == null) "请输入数字" else it.error() } })) ?: return@launch
            val prices = with(text) ?: return@launch
            overlay.withLoading { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.chargingHistoryRepository.savePrices(it.vin, prices) } }
                .onSuccess { onChanged() }.onFailure { overlay.toast(it.userMessage) }
        }
        val saved = m.savedCents
        val title = when {
            saved == null -> "这个月没有行驶里程，算不出省了多少"
            saved >= 0 -> "比开油车大约省 ${Formats.price(saved)}"
            else -> "比开油车大约多花 ${Formats.price(-saved)}"
        }
        AppCard(title, action = "改价格", onAction = { edit() }) {
            HintText(
                "这个月开了 ${Formats.mileage(m.distanceKm)}，按油车百公里 ${Formats.trimZero(p.fuelLitersPer100Km.toString())} 升、每升 ${yuan(p.fuelCentsPerLiter)} 元估算。家里充电按每度 ${yuan(p.homeCentsPerKwh)} 元计算。",
            )
        }
    }

    @Composable
    private fun RecordCard(r: ChargingRecord) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(r.name.ifEmpty { r.place.label }, maxLines = 1)
                    HintText("${DateTimes.formatMillis(r.startedAtMillis, "MM-dd HH:mm")} · ${minutesText(r.minutes)} · ${r.fromPercent}% → ${r.toPercent}%", maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText("${Formats.number(r.energyKwh, 1)} 度", maxLines = 1)
                    HintText(if (r.place == ChargePlace.HOME) "约 ${Formats.price(r.costCents)}" else Formats.price(r.costCents), maxLines = 1)
                }
            }
        }
    }

    private fun dayOf(r: ChargingRecord) = DateTimes.fromMillis(r.startedAtMillis).toLocalDateTime(TimeZone.currentSystemDefault()).dayOfMonth
    private fun yuan(cents: Long) = Formats.price(cents, symbol = "")
    private fun Double.oneDecimal() = (this * 10).roundToInt() / 10.0
}

internal fun minutesText(minutes: Int): String = when {
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0 -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
}
