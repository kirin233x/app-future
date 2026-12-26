package com.carai.app.domain.charging

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.jsonBody
import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

@Serializable
enum class ChargePlace(private val zh: String, private val en: String) {
    @SerialName("public") PUBLIC("公共充电", "Public"),
    @SerialName("home") HOME("家里", "Home");

    val label: String get() = tr(zh, en)
}

/** 一次充电。[costCents]：公共充电是实付金额；家里按 [ChargingPrices.homeCentsPerKwh] 估算 */
@Serializable
data class ChargingRecord(
    val id: String,
    val place: ChargePlace = ChargePlace.PUBLIC,
    val name: String = "",
    val startedAtMillis: Long = 0,
    val minutes: Int = 0,
    val energyKwh: Double = 0.0,
    val fromPercent: Int = 0,
    val toPercent: Int = 0,
    val costCents: Long = 0,
)

/** 用来估算花费的价格，用户自己填 */
@Serializable
data class ChargingPrices(val homeCentsPerKwh: Long = 60, val fuelCentsPerLiter: Long = 780, val fuelLitersPer100Km: Double = 8.0) {
    /** 不合格时的提示，合格时为 null */
    fun error(): String? = when {
        homeCentsPerKwh !in 0..MAX_CENTS -> tr("电价应在 0 到 ${MAX_CENTS / 100} 元之间", "Electricity price must be between ¥0 and ¥${MAX_CENTS / 100}")
        fuelCentsPerLiter !in 1..MAX_CENTS -> tr("油价应在 0 到 ${MAX_CENTS / 100} 元之间", "Gas price must be between ¥0 and ¥${MAX_CENTS / 100}")
        fuelLitersPer100Km !in 1.0..MAX_LITERS -> tr("油耗应在 1 到 ${MAX_LITERS.toInt()} 升之间", "Fuel use must be between 1 and ${MAX_LITERS.toInt()} L")
        else -> null
    }

    companion object {
        const val MAX_CENTS = 2_000L
        const val MAX_LITERS = 30.0
    }
}

/** 一个月的充电情况。[distanceKm] 是这个月开了多远，用来和油车比花费；[records] 新的在前 */
@Serializable
data class ChargingMonth(val records: List<ChargingRecord> = emptyList(), val distanceKm: Double = 0.0, val prices: ChargingPrices = ChargingPrices()) {
    val energyKwh: Double get() = records.sumOf { it.energyKwh }
    val costCents: Long get() = records.sumOf { it.costCents }

    /** 开同样的里程，油车大约要多花多少；没有充电或没有里程时算不出来 */
    val savedCents: Long?
        get() = if (records.isEmpty() || distanceKm <= 0) null else (distanceKm / 100 * prices.fuelLitersPer100Km * prices.fuelCentsPerLiter).roundToLong() - costCents
}

/** 「2026-12」这样的月份 */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    val firstDay: LocalDate get() = LocalDate(year, month, 1)
    val days: Int get() = plus(1).firstDay.toEpochDays() - firstDay.toEpochDays()
    val title: String get() = tr("$year 年 $month 月", "$year-${month.toString().padStart(2, '0')}")

    fun plus(months: Int): YearMonth = of(firstDay.plus(months, DateTimeUnit.MONTH))
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.month })
    override fun toString() = "$year-${month.toString().padStart(2, '0')}"

    companion object {
        fun of(date: LocalDate) = YearMonth(date.year, date.monthNumber)
    }
}

interface ChargingHistoryRepository {
    suspend fun month(vin: String, month: YearMonth): AppResult<ChargingMonth>
    /** 改价格后，家里充电的花费由服务端重新估算 */
    suspend fun savePrices(vin: String, prices: ChargingPrices): AppResult<ChargingPrices>
}

class RemoteChargingHistoryRepository(private val http: HttpClient) : ChargingHistoryRepository {
    override suspend fun month(vin: String, month: YearMonth) =
        http.get<ApiEnvelope<ChargingMonth>>("/vehicles/$vin/charging-records", mapOf("month" to month.toString())).unwrap()
    override suspend fun savePrices(vin: String, prices: ChargingPrices): AppResult<ChargingPrices> =
        prices.error()?.let { AppResult.Failure(AppError.Validation(it)) }
            ?: http.put<ApiEnvelope<ChargingPrices>>("/vehicles/$vin/charging-prices", jsonBody(prices)).unwrap()
}
