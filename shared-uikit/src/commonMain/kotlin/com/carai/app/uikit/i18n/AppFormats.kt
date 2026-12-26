package com.carai.app.uikit.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.AppLocale
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.StringTable
import com.carai.app.core.i18n.i18n
import kotlinx.datetime.LocalDate

/** 当前语言，由 AppTheme 提供。static：切换语言时整页重组，没有直接读它的地方（文案、日期、错误提示）也会更新 */
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.DEFAULT }

/** 取当前语言的一整套实现：`val s = LoginTexts.current()` */
@Composable
@ReadOnlyComposable
fun <T> StringTable<T>.current(): T = of(LocalAppLanguage.current)

object AppFormats {
    /** 当前语言的日期 / 数字格式：`AppFormats.current.date(time)` */
    val current: LocaleFormats @Composable @ReadOnlyComposable get() = LocaleFormats.of(LocalAppLanguage.current)

    /** 日历、日期选择器用。[weekTitles] 周日开头 */
    val weekTitles: List<String> get() = i18n("ui_week_titles").split(',')
    fun month(n: Int): String = i18n("ui_months").split(',')[n - 1]
    fun yearMonth(year: Int, month: Int): String = i18n("ui_year_month", year, month(month))
    fun monthDay(date: LocalDate): String =
        i18n("ui_month_day", month(date.monthNumber), date.dayOfMonth, LocaleFormats.of(AppLocale.current).weekday(date.dayOfWeek))
}
