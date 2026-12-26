package com.carai.app.domain.scene

import com.carai.app.core.i18n.text

internal object SceneTexts {
    val otherAction by text(zh = "其他操作", en = "Other action")
    fun climateAt(temperature: String) = text(zh = "空调 $temperature", en = "Climate $temperature").value
    val everyDay by text(zh = "每天", en = "every day")
    val monToFri by text(zh = "周一到周五", en = "Mon to Fri")
    val weekends by text(zh = "周末", en = "weekends")
    val listSeparator by text(zh = "、", en = ", ")
    val weekPrefix by text(zh = "周", en = "")
    val dayNames by text(zh = "一,二,三,四,五,六,日", en = "Mon,Tue,Wed,Thu,Fri,Sat,Sun")
    fun warningOf(command: String, warning: String) = text(zh = "$command：$warning", en = "$command: $warning").value
    val nameRequired by text(zh = "请给场景起个名字", en = "Name the scene")
    val noActions by text(zh = "至少添加一个操作", en = "Add at least one action")
    fun maxActions(max: Int) = text(zh = "最多 $max 个操作", en = "Up to $max actions").value
    fun actionUnsupported(action: String) = text(zh = "这款车不支持「$action」", en = "This vehicle doesn't support “$action”").value
    val noDays by text(zh = "请选择哪几天执行", en = "Choose which days to run")
    fun riskyInSchedule(action: String) = text(zh = "定时场景里不能有「$action」，需要有人确认周围安全", en = "A scheduled scene can't include “$action”, because someone must check that the area is safe").value
    val leaveForWork by text(zh = "上班出发", en = "Leave for work")
    val leavingTheCar by text(zh = "离车检查", en = "Leaving the car")
    val winterWarmup by text(zh = "冬天热车", en = "Winter warm-up")
    val fastChargingTrip by text(zh = "去快充", en = "Fast charging trip")
}
