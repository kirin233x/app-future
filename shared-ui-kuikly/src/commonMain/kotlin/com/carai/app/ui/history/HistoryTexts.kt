package com.carai.app.ui.history

import com.carai.app.core.i18n.text

internal object HistoryTexts {
    val chargingStats by text(zh = "充电统计", en = "Charging stats")
    val previousMonth by text(zh = "上个月", en = "Previous month")
    val nextMonth by text(zh = "下个月", en = "Next month")
    val noCharging by text(zh = "这个月没有充电记录", en = "No charging this month")
    val energyCharged by text(zh = "充电量", en = "Energy charged")
    val kwhUnit by text(zh = "度", en = "kWh")
    val cost by text(zh = "花费", en = "Cost")
    val cny by text(zh = "元", en = "CNY")
    val sessions by text(zh = "次数", en = "Sessions")
    val timesUnit by text(zh = "次", en = "")
    val dailyCharging by text(zh = "每天充电", en = "Daily charging")
    val chartUnit by text(zh = "单位：度", en = "Unit: kWh")
    val kwhSuffix by text(zh = " 度", en = " kWh")
    val homeElectricityPrice by text(zh = "家里电价", en = "Home electricity price")
    fun pricePerKwh(price: String) = text(zh = "$price 元 / 度", en = "¥$price / kWh").value
    val gasPrice by text(zh = "油价", en = "Gas price")
    fun pricePerLiter(price: String) = text(zh = "$price 元 / 升", en = "¥$price / L").value
    val comparedCar by text(zh = "对比的油车油耗", en = "Gas car used for comparison")
    fun litersPer100Km(liters: String) = text(zh = "$liters 升 / 百公里", en = "$liters L / 100 km").value
    val editPrices by text(zh = "修改价格", en = "Edit prices")
    val notANumber by text(zh = "请输入数字", en = "Enter a number")
    val savingUnknown by text(zh = "这个月没有行驶里程，算不出省了多少", en = "No distance this month, so savings can't be estimated")
    fun savedAbout(amount: String) = text(zh = "比开油车大约省 $amount", en = "About $amount saved vs gas").value
    fun costMoreAbout(amount: String) = text(zh = "比开油车大约多花 $amount", en = "About $amount more than gas").value
    val editPricesShort by text(zh = "改价格", en = "Edit prices")
    fun savingBasis(distance: String, liters: String, fuelPrice: String, homePrice: String) = text(zh = "这个月开了 $distance，按油车百公里 $liters 升、每升 $fuelPrice 元估算。家里充电按每度 $homePrice 元计算。", en = "You drove $distance this month. Estimated with a gas car using $liters L per 100 km at ¥$fuelPrice per liter, and home charging at ¥$homePrice per kWh.").value
    fun kwh(energy: String) = text(zh = "$energy 度", en = "$energy kWh").value
    fun aboutPrice(price: String) = text(zh = "约 $price", en = "About $price").value
    fun minutes(minutes: Int) = text(zh = "$minutes 分钟", en = "$minutes min").value
    fun hours(hours: Int) = text(zh = "$hours 小时", en = "$hours h").value
    fun hoursMinutes(hours: Int, minutes: Int) = text(zh = "$hours 小时 $minutes 分钟", en = "$hours h $minutes min").value
    val noTrips by text(zh = "还没有行程记录", en = "No trips yet")
    fun kilometers(distance: String) = text(zh = "$distance 公里", en = "$distance km").value
    fun energyUsedAmount(energy: String) = text(zh = "用电 $energy 度", en = "$energy kWh used").value
    fun score(score: Int) = text(zh = "$score 分", en = "Score $score").value
    val unknownPlace by text(zh = "未知地点", en = "Unknown place")
    val tripDetails by text(zh = "行程详情", en = "Trip details")
    val confirmDeleteTrip by text(zh = "删除这条行程？", en = "Delete this trip?")
    val deleteTripHint by text(zh = "删除后不能恢复，行车报告里的统计不受影响", en = "This can't be undone. Driving report statistics are not affected.")
    val duration by text(zh = "时长", en = "Duration")
    val minuteUnit by text(zh = "分钟", en = "min")
    val drivingBehavior by text(zh = "驾驶情况", en = "Driving behavior")
    fun ratedScore(score: Int) = text(zh = "评分 $score 分", en = "Score $score").value
    val tooShortToScore by text(zh = "行程太短，没有评分", en = "Trip too short to score")
    val battery by text(zh = "电量", en = "Battery")
    val energyUsed by text(zh = "用电", en = "Energy used")
    val averageSpeed by text(zh = "平均速度", en = "Average speed")
    val topSpeed by text(zh = "最高速度", en = "Top speed")
    val hardAcceleration by text(zh = "急加速", en = "Hard acceleration")
    fun times(count: Int) = text(zh = "$count 次", en = "$count").value
    val hardBraking by text(zh = "急刹车", en = "Hard braking")
    val sharpTurns by text(zh = "急转弯", en = "Sharp turns")
    val deleteTrip by text(zh = "删除行程", en = "Delete trip")
}
