package com.carai.app.ui.service

import com.carai.app.core.i18n.text

internal object ServiceTexts {
    val vehicle by text(zh = "车辆", en = "Vehicle")
    val addVehicle by text(zh = "去绑定", en = "Add one")
    val chooseVehicle by text(zh = "选择车辆", en = "Choose a vehicle")
    val city by text(zh = "城市", en = "City")
    val store by text(zh = "门店", en = "Store")
    val select by text(zh = "请选择", en = "Select")
    fun noStores(city: String) = text(zh = "${city}暂时没有门店，换个城市试试", en = "No stores in $city yet. Try another city.").value
    val chooseStore by text(zh = "选择门店", en = "Choose a store")
    val date by text(zh = "日期", en = "Date")
    val notes by text(zh = "备注", en = "Notes")
    val optional by text(zh = "选填", en = "Optional")
    val book by text(zh = "提交预约", en = "Book")
    val bookingSubmitted by text(zh = "预约已提交", en = "Booking submitted")
    val viewBooking by text(zh = "查看预约", en = "View booking")
    val confirmCancelBooking by text(zh = "取消预约？", en = "Cancel this booking?")
    val cancelBooking by text(zh = "取消预约", en = "Cancel booking")
    val keepBooking by text(zh = "再想想", en = "Keep booking")
    fun rescheduled(date: String) = text(zh = "已改到 $date，等门店确认", en = "Moved to $date. Waiting for the store to confirm.").value
    val myBookings by text(zh = "我的预约", en = "My bookings")
    val noBookings by text(zh = "还没有预约", en = "No bookings yet")
    val contactStore by text(zh = "联系门店", en = "Contact store")
    val reschedule by text(zh = "改期", en = "Reschedule")
    fun defaultArea(error: String) = text(zh = "$error，已显示默认位置附近", en = "$error Showing the default area.").value
    val fast by text(zh = "快充", en = "Fast")
    val available by text(zh = "有空闲", en = "Available")
    val cheapestFirst by text(zh = "价格低优先", en = "Cheapest first")
    val noStations by text(zh = "附近没有充电站", en = "No charging stations nearby")
    val noStationsMatch by text(zh = "没有符合条件的充电站", en = "No stations match")
    val slow by text(zh = "慢充", en = "Slow")
    fun freeOf(total: Int) = text(zh = "空闲 / 共 $total 桩", en = "free of $total").value
    val perKwh by text(zh = "每度电", en = "per kWh")
    val supportAndRescue by text(zh = "客服与救援", en = "Support and rescue")
    val roadsideAssistance by text(zh = "道路救援", en = "Roadside assistance")
    val rescueHint by text(zh = "24 小时，事故与抛锚均可呼叫", en = "24/7 for accidents and breakdowns")
    val call by text(zh = "呼叫", en = "Call")
    val onlineSupport by text(zh = "在线客服", en = "Online support")
}
