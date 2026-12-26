package com.carai.app.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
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
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 充电统计：按月看电量、花费、和油车比省了多少，以及每次充电 */
@Page(Pages.CHARGING_HISTORY)
internal class ChargingHistoryPage : AppPage() {
    @Composable
    override fun Content() {
        val now = remember { YearMonth.of(DateTimes.today(clock = graph.clock)) }
        var month by remember { mutableStateOf(now) }
        val data = rememberResource(month) { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.chargingHistoryRepository.month(it.vin, month) } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("history_charging_stats"), topInset)
            Row(Modifier.fillMaxWidth().background(AppColors.cardBg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                AppIconButton(AppIcons.BACK, i18n("history_previous_month")) { month = month.plus(-1) }
                TitleText(month.title)
                AppIconButton(AppIcons.ARROW_RIGHT, i18n("history_next_month"), enabled = month < now) { month = month.plus(1) }
            }
            Box(Modifier.weight(1f)) {
                StateView(data.loadState, onRetry = data::reload) { data.value?.let { MonthView(month, it) { data.reload() } } }
            }
        }
    }

    @Composable
    private fun MonthView(month: YearMonth, m: ChargingMonth, onPricesChanged: () -> Unit) {
        if (m.records.isEmpty()) {
            EmptyView(i18n("history_no_charging"), icon = AppIcons.CHARGE)
            return
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "total") {
                AppCard {
                    StatisticRow(3) { i ->
                        val size = AppFonts.title * 1.1f
                        when (i) {
                            0 -> Statistic(i18n("history_energy_charged"), m.energyKwh, unit = i18n("history_kwh_unit"), decimals = 1, size = size, align = Alignment.CenterHorizontally)
                            1 -> Statistic(i18n("history_cost"), m.costCents / 100.0, unit = i18n("history_cny"), decimals = 2, size = size, align = Alignment.CenterHorizontally)
                            else -> Statistic(i18n("history_sessions"), m.records.size.toDouble(), unit = i18n("history_times_unit"), size = size, align = Alignment.CenterHorizontally)
                        }
                    }
                }
            }
            item(key = "saved") { SavedCard(m, onPricesChanged) }
            item(key = "chart") {
                AppCard(i18n("history_daily_charging"), subtitle = i18n("history_chart_unit")) {
                    val byDay = remember(m) { m.records.groupBy { dayOf(it) } }
                    fun series(place: ChargePlace) = ChartSeries(place.label, (1..month.days).map { d -> byDay[d].orEmpty().filter { it.place == place }.sumOf { it.energyKwh }.oneDecimal() })
                    BarChart((1..month.days).map { "$it" }, ChargePlace.entries.map { series(it) }, stacked = true, unit = i18n("history_kwh_suffix"))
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
            val fields = listOf(i18n("history_home_electricity_price") to i18n("history_price_per_kwh", yuan(p.homeCentsPerKwh)), i18n("history_gas_price") to i18n("history_price_per_liter", yuan(p.fuelCentsPerLiter)), i18n("history_compared_car") to i18n("history_liters_per100_km", Formats.trimZero(p.fuelLitersPer100Km.toString())))
            val i = overlay.actionSheet(fields.map { (t, v) -> SheetAction(t, description = v) }, i18n("history_edit_prices")) ?: return@launch
            fun with(text: String): ChargingPrices? = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }?.let { n ->
                when (i) {
                    0 -> p.copy(homeCentsPerKwh = (n * 100).roundToLong())
                    1 -> p.copy(fuelCentsPerLiter = (n * 100).roundToLong())
                    else -> p.copy(fuelLitersPer100Km = n)
                }
            }
            val initial = when (i) { 0 -> yuan(p.homeCentsPerKwh); 1 -> yuan(p.fuelCentsPerLiter); else -> Formats.trimZero(p.fuelLitersPer100Km.toString()) }
            val text = overlay.prompt(PromptSpec(fields[i].first, initial = initial, maxLength = 6, validate = { t -> with(t).let { if (it == null) i18n("history_not_a_number") else it.error() } })) ?: return@launch
            val prices = with(text) ?: return@launch
            overlay.withLoading { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.chargingHistoryRepository.savePrices(it.vin, prices) } }
                .onSuccess { onChanged() }.onFailure { overlay.toast(it.userMessage) }
        }
        val saved = m.savedCents
        val title = when {
            saved == null -> i18n("history_saving_unknown")
            saved >= 0 -> i18n("history_saved_about", Formats.price(saved))
            else -> i18n("history_cost_more_about", Formats.price(-saved))
        }
        AppCard(title, action = i18n("history_edit_prices_short"), onAction = { edit() }) {
            HintText(
                i18n("history_saving_basis", Formats.mileage(m.distanceKm), Formats.trimZero(p.fuelLitersPer100Km.toString()), yuan(p.fuelCentsPerLiter), yuan(p.homeCentsPerKwh)),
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
                    BodyText(i18n("history_kwh", Formats.number(r.energyKwh, 1)), maxLines = 1)
                    HintText(if (r.place == ChargePlace.HOME) i18n("history_about_price", Formats.price(r.costCents)) else Formats.price(r.costCents), maxLines = 1)
                }
            }
        }
    }

    private fun dayOf(r: ChargingRecord) = DateTimes.fromMillis(r.startedAtMillis).toLocalDateTime(TimeZone.currentSystemDefault()).dayOfMonth
    private fun yuan(cents: Long) = Formats.price(cents, symbol = "")
    private fun Double.oneDecimal() = (this * 10).roundToInt() / 10.0
}

internal fun minutesText(minutes: Int): String = when {
    minutes < 60 -> i18n("history_minutes", minutes)
    minutes % 60 == 0 -> i18n("history_hours", minutes / 60)
    else -> i18n("history_hours_minutes", minutes / 60, minutes % 60)
}
