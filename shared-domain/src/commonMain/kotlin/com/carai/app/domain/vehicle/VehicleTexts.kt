package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.text

internal object VehicleTexts {
    fun chargeLimitRange(min: Int, max: Int) = text(zh = "充电上限只能在 $min% 到 $max% 之间", en = "Charge limit must be between $min% and $max%").value
    val sameStartAndEnd by text(zh = "开始和结束时间不能相同", en = "Start and end times can't be the same")
    fun featureUnsupported(feature: String) = text(zh = "这款车不支持$feature", en = "This vehicle doesn't support $feature").value
    val commandRunning by text(zh = "指令执行中，请稍候", en = "Already in progress, please wait")
    val invalidVin by text(zh = "请输入 17 位车架号（不含 I、O、Q）", en = "Enter the 17-character VIN (no I, O or Q)")
    val commandFailed by text(zh = "指令执行失败", en = "The command failed")
    val ownerOnly by text(zh = "只有车主能使用这个功能", en = "Only the owner can use this")
    fun notPermitted(permission: String) = text(zh = "车主没有授权你使用「$permission」", en = "The owner hasn't given you access to “$permission”").value
    val nameEmpty by text(zh = "名称不能为空", en = "Name can't be empty")
    fun nameTooLong(max: Int) = text(zh = "最多 $max 个字", en = "Up to $max characters").value
    val invalidPlate by text(zh = "请输入正确的车牌号", en = "Enter a valid plate number")
    val nameRequired by text(zh = "请填写对方的称呼", en = "Enter a name for this person")
    val invalidPhone by text(zh = "请输入正确的手机号", en = "Enter a valid phone number")
    val shareWithSelf by text(zh = "不能授权给自己", en = "You can't share with yourself")
    val endTimePast by text(zh = "到期时间要晚于现在", en = "End time must be in the future")
}
