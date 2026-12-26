package com.carai.app.domain.charging

import com.carai.app.core.i18n.text

internal object ChargingTexts {
    fun electricityPriceRange(max: Long) = text(zh = "电价应在 0 到 $max 元之间", en = "Electricity price must be between ¥0 and ¥$max").value
    fun gasPriceRange(max: Long) = text(zh = "油价应在 0 到 $max 元之间", en = "Gas price must be between ¥0 and ¥$max").value
    fun fuelUseRange(max: Int) = text(zh = "油耗应在 1 到 $max 升之间", en = "Fuel use must be between 1 and $max L").value
    fun monthTitle(month: Int, year: Int) = text(zh = "$year 年 $month 月", en = "$month/$year").value
    fun chargingPercent(percent: Int) = text(zh = "正在充电 $percent%", en = "Charging $percent%").value
    fun chargingDetail(minutes: Int, time: String) = text(zh = "约 $minutes 分钟充满 · $time 更新", en = "About $minutes min to full · updated $time").value
}
