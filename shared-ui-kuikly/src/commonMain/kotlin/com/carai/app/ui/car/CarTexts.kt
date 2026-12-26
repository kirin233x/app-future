package com.carai.app.ui.car

import com.carai.app.core.i18n.text

internal object CarTexts {
    val addVehicle by text(zh = "绑定车辆", en = "Add vehicle")
    val vin by text(zh = "车架号（VIN）", en = "VIN")
    val vinFormat by text(zh = "17 位字母与数字", en = "17 letters and digits")
    val scanToFillIn by text(zh = "扫码填写", en = "Scan to fill in")
    val invalidVin by text(zh = "不是有效的车架号", en = "Not a valid VIN")
    val vinHint by text(zh = "可在行驶证或前挡风玻璃左下角查看", en = "Find it on the registration card or at the lower left of the windshield")
    val mockVinHint by text(zh = "\nMock 环境可用：LCARA100000000009", en = "\nFor mock data: LCARA100000000009")
    val add by text(zh = "绑定", en = "Add")
    val loginHint by text(zh = "登录并绑定车辆后，可远程查看车况与控车", en = "Sign in and add your vehicle to check its status and control it remotely")
    val noVehicle by text(zh = "还没有绑定车辆", en = "No vehicle yet")
    val sharedWithMe by text(zh = "别人授权给我的车", en = "Vehicles shared with me")
    val addNewVehicle by text(zh = "绑定新车辆", en = "Add a vehicle")
    val switchVehicle by text(zh = "切换车辆", en = "Switch vehicle")
    val manageVehicles by text(zh = "管理车辆", en = "Manage vehicles")
    val returnVehicle by text(zh = "归还车辆", en = "Return vehicle")
    val removeVehicle by text(zh = "解绑车辆", en = "Remove vehicle")
    val savedForVehicle by text(zh = "已保存，车辆联网后生效", en = "Saved. Takes effect when the vehicle is online.")
    val chargingSettings by text(zh = "充电设置", en = "Charging settings")
    fun chargeLimit(percent: Int) = text(zh = "充电上限 $percent%", en = "Charge limit $percent%").value
    val chargeLimitHint by text(zh = "日常用车不必每次充满，长途出行前再调到 100%", en = "A full charge isn't needed every day. Set it to 100% before a long trip.")
    val scheduledCharging by text(zh = "预约充电", en = "Scheduled charging")
    val scheduleHint by text(zh = "插上充电枪后，到开始时间才充电；到结束时间或充到上限时停止。", en = "Once plugged in, charging waits for the start time and stops at the end time or the charge limit.")
    val dailySchedule by text(zh = "每天按时段充电", en = "Charge on a daily schedule")
    val dailyScheduleHint by text(zh = "适合用夜间的低价电", en = "Good for cheaper overnight rates")
    val controlHistory by text(zh = "控车记录", en = "Control history")
    val noControlHistory by text(zh = "还没有控车记录", en = "No control history yet")
    val otherAction by text(zh = "其他操作", en = "Other action")
    val succeeded by text(zh = "成功", en = "Succeeded")
    val failed by text(zh = "失败", en = "Failed")
    val inProgress by text(zh = "执行中", en = "In progress")
    val drivingReport by text(zh = "行车报告", en = "Driving report")
    val totalDistance by text(zh = "总里程", en = "Total distance")
    val drivingTime by text(zh = "行驶时长", en = "Driving time")
    val hourUnit by text(zh = "小时", en = "h")
    val distanceHint by text(zh = "没有开车的日子不计入", en = "Days without driving are not counted")
    val energyUse by text(zh = "电耗", en = "Energy use")
    val whereEnergyWent by text(zh = "用电去向", en = "Where energy went")
    val totalEnergy by text(zh = "总用电", en = "Total energy")
    val drivingScore by text(zh = "驾驶评分", en = "Driving score")
    fun overallScore(score: Int) = text(zh = "综合 $score 分", en = "Overall $score").value
    val smooth by text(zh = "平稳", en = "Smooth")
    val efficient by text(zh = "节能", en = "Efficient")
    val safe by text(zh = "安全", en = "Safe")
    val focused by text(zh = "专注", en = "Focused")
    val score by text(zh = "评分", en = "Score")
    fun sharedBy(owner: String) = text(zh = "${owner}授权给你", en = "Shared by $owner").value
    val editName by text(zh = "修改名称", en = "Edit name")
    val licensePlate by text(zh = "车牌", en = "License plate")
    val notSet by text(zh = "未填写", en = "Not set")
    val editLicensePlate by text(zh = "修改车牌", en = "Edit license plate")
    val plateHint by text(zh = "未上牌可留空", en = "Leave empty if not registered yet")
    val current by text(zh = "当前车辆", en = "Current")
    val currentHint by text(zh = "首页和控车都用这辆", en = "Home and controls")
    val setAsCurrent by text(zh = "设为当前车辆", en = "Set as current vehicle")
    fun invitedBy(owner: String) = text(zh = "${owner}邀请你用车", en = "$owner invited you to use a vehicle").value
    fun inviteDetail(permissions: String, until: String) = text(zh = "你可以使用：$permissions\n$until", en = "You can use: $permissions\n$until").value
    val decline by text(zh = "拒绝", en = "Decline")
    val accept by text(zh = "接受", en = "Accept")
    fun added(name: String) = text(zh = "已添加「$name」", en = "Added “$name”").value
    val returnShort by text(zh = "归还", en = "Return")
    val remove by text(zh = "解绑", en = "Remove")
    val returnEffect by text(zh = "归还后不能再控车，需要车主重新邀请", en = "You will no longer be able to control it unless the owner invites you again")
    val removeEffect by text(zh = "解绑后将无法远程控车，授权给别人的也会一起收回", en = "You will no longer be able to control it, and access you shared will be revoked")
    fun confirmAction(action: String, name: String) = text(zh = "$action「$name」？", en = "$action “$name”?").value
    val sentryEvents by text(zh = "哨兵记录", en = "Sentry events")
    val noEvents by text(zh = "没有异常记录\n锁车后打开哨兵模式才会录像", en = "No events\nTurn on Sentry Mode after locking to record")
    val newBadge by text(zh = "新", en = "New")
    val confirmDeleteEvent by text(zh = "删除这条记录？", en = "Delete this event?")
    val deleteEventHint by text(zh = "截图和录像会一起删除，不能恢复", en = "Its images and video will be deleted too. This can't be undone.")
    val eventDetails by text(zh = "记录详情", en = "Event details")
    val noVideo by text(zh = "没有录像，或录像已过期", en = "No video, or it has expired")
    val playVideo by text(zh = "播放录像", en = "Play video")
    val deleteEvent by text(zh = "删除记录", en = "Delete event")
    fun confirmInstallNow(version: String) = text(zh = "现在安装 $version？", en = "Install $version now?").value
    fun confirmInstallAt(time: String) = text(zh = "在 $time 安装？", en = "Install at $time?").value
    fun installWarning(minutes: Int) = text(zh = "安装约需 $minutes 分钟，期间不能开车，也不能远程控车。请把车停在安全的地方，并确认车里没有人和宠物。", en = "Installation takes about $minutes min. You can't drive or control the vehicle during that time. Park somewhere safe and make sure no people or pets are inside.").value
    val install by text(zh = "安装", en = "Install")
    val verifyToInstall by text(zh = "验证身份以安装车辆系统", en = "Verify your identity to install vehicle software")
    val scheduled by text(zh = "已预约", en = "Scheduled")
    val softwareUpdate by text(zh = "系统升级", en = "Software update")
    fun currentVersion(version: String) = text(zh = "当前版本 $version", en = "Current version $version").value
    fun installedOn(date: String) = text(zh = "$date 安装", en = "Installed $date").value
    val upToDate by text(zh = "已是最新版本", en = "Up to date")
    val updateConditions by text(zh = "只在车辆停好、上锁并且电量足够时进行。", en = "Runs only when the vehicle is parked, locked and has enough charge.")
    val autoUpdate by text(zh = "夜间自动升级", en = "Automatic overnight updates")
    val autoUpdateHint by text(zh = "有新版本时，凌晨自动下载并安装", en = "Download and install new versions overnight")
    val scheduleCancelled by text(zh = "已取消预约", en = "Schedule cancelled")
    val whenToInstall by text(zh = "什么时候安装", en = "When to install")
    fun newVersion(version: String) = text(zh = "新版本 $version", en = "New version $version").value
    fun updateSize(gigabytes: String, minutes: Int) = text(zh = "$gigabytes GB · 安装约 $minutes 分钟", en = "$gigabytes GB · about $minutes min to install").value
    val downloading by text(zh = "正在下载，可以离开这个页面", en = "Downloading. You can leave this page.")
    val installing by text(zh = "正在安装，请不要开车", en = "Installing. Please don't drive.")
    fun willInstallAt(time: String) = text(zh = "将在 $time 安装", en = "Will install at $time").value
    fun lastUpdateFailed(reason: String) = text(zh = "上次升级没有成功：$reason", en = "The last update failed: $reason").value
    val schedule by text(zh = "预约安装", en = "Schedule")
    val installNow by text(zh = "现在安装", en = "Install now")
    val cancelSchedule by text(zh = "取消预约", en = "Cancel schedule")
    val downloadAgain by text(zh = "重新下载", en = "Download again")
    val download by text(zh = "下载", en = "Download")
    val vehicleControls by text(zh = "车辆控制", en = "Vehicle controls")
    val heatingAndDefrost by text(zh = "加热与除霜", en = "Heating and defrost")
    val climate by text(zh = "空调", en = "Climate")
    fun cabinAt(temperature: String) = text(zh = "车内 $temperature", en = "Cabin $temperature").value
    val lowerTemperature by text(zh = "降低温度", en = "Lower temperature")
    val on by text(zh = "运行中", en = "On")
    val off by text(zh = "已关闭", en = "Off")
    val raiseTemperature by text(zh = "升高温度", en = "Raise temperature")
    val turnOff by text(zh = "关闭", en = "Turn off")
    val applyTemperature by text(zh = "应用温度", en = "Apply temperature")
    val turnOnClimate by text(zh = "打开空调", en = "Turn on climate")
    val locked by text(zh = "已上锁", en = "Locked")
    val unlocked by text(zh = "已解锁", en = "Unlocked")
    fun climateAt(temperature: String) = text(zh = "空调 $temperature", en = "Climate $temperature").value
    val windowsOpen by text(zh = "车窗已开", en = "Windows open")
    val windows by text(zh = "车窗", en = "Windows")
    val trunkOpen by text(zh = "后备箱已开", en = "Trunk open")
    val trunk by text(zh = "后备箱", en = "Trunk")
    val find by text(zh = "寻车", en = "Find")
    val vehicleModes by text(zh = "车辆模式", en = "Vehicle modes")
    fun confirmCommand(command: String) = text(zh = "确认$command？", en = "$command?").value
    fun verifyForCommand(command: String) = text(zh = "验证身份以$command", en = "Verify your identity: $command").value
    fun commandDone(command: String) = text(zh = "${command}成功", en = "$command: done").value
    val quickControls by text(zh = "快捷控车", en = "Quick controls")
    val yourCar by text(zh = "用车", en = "Your car")
    fun sharedByUntil(owner: String, until: String) = text(zh = "${owner}授权给你 · $until", en = "Shared by $owner · $until").value
    val noLocation by text(zh = "暂时没有位置信息", en = "Location is not available")
    val parkedLocation by text(zh = "车辆停放位置", en = "Parked location")
    val cabin by text(zh = "车内温度", en = "Cabin")
    val charging by text(zh = "充电设置", en = "Charging")
    val energy by text(zh = "充电统计", en = "Energy")
    val report by text(zh = "行车报告", en = "Report")
    val sentry by text(zh = "哨兵记录", en = "Sentry")
    val sharing by text(zh = "用车授权", en = "Sharing")
    val updates by text(zh = "系统升级", en = "Updates")
    val range by text(zh = "预计续航", en = "Range")
    val notLocked by text(zh = "未上锁", en = "Unlocked")
    fun updatedAt(time: String) = text(zh = "更新于 $time", en = "Updated $time").value
    fun chargingStatus(minutes: Int, updated: String) = text(zh = "充电中 · 约 $minutes 分钟充满 · $updated", en = "Charging · about $minutes min to full · $updated").value
    val tirePressure by text(zh = "胎压", en = "Tire pressure")
    val tiresNormal by text(zh = "四轮正常", en = "All tires normal")
    fun badTires(count: Int) = text(zh = "$count 个轮胎异常，请尽快检查", en = "Tires needing attention: $count. Please check soon.").value
    val noExpiry by text(zh = "长期有效", en = "No expiry")
    fun expiresAt(time: String) = text(zh = "$time 到期", en = "Expires $time").value
    val viewStatusOnly by text(zh = "只能查看车况", en = "View status only")
    val sharedAccess by text(zh = "用车授权", en = "Shared access")
    fun sharedVehicleHint(owner: String) = text(zh = "这辆车是${owner}授权给你的，只有车主能再授权给别人", en = "$owner shared this vehicle with you. Only the owner can share it with others.").value
    val noShares by text(zh = "还没有授权给别人\n授权后，对方用自己的手机就能控车", en = "Not shared with anyone\nPeople you share with can control the vehicle from their own phones")
    val shareAccess by text(zh = "授权给别人", en = "Share access")
    val shareGone by text(zh = "这条授权已经移除了", en = "This access has already been removed")
    val editAccess by text(zh = "修改授权", en = "Edit access")
    val verifyToShare by text(zh = "验证身份以授权用车", en = "Verify your identity to share access")
    val invitationSent by text(zh = "已发送邀请，等待对方接受", en = "Invitation sent")
    val savedNow by text(zh = "已保存，立即生效", en = "Saved. Takes effect now.")
    fun confirmRemoveShare(name: String) = text(zh = "移除「$name」的授权？", en = "Remove access for “$name”?").value
    val removeShareHint by text(zh = "移除后对方马上不能再控车", en = "They will lose control of the vehicle right away")
    val removeAccessShort by text(zh = "移除", en = "Remove")
    val shareWith by text(zh = "授权给谁", en = "Share with")
    val shareNameHint by text(zh = "称呼，如「小李」", en = "What to call them, e.g. Alex")
    val sharePhoneHint by text(zh = "对方登录 App 用的手机号", en = "Phone number they sign in with")
    val theyCan by text(zh = "对方可以", en = "They can")
    val permissionsHint by text(zh = "电量、续航和车门状态总是可以看。对方不能再授权给别人，也不能修改车辆资料。", en = "Battery, range and door status are always visible. They can't share access with others or edit the vehicle.")
    val duration by text(zh = "期限", en = "Duration")
    val untilHint by text(zh = "借车时建议设置到期时间，到时自动收回", en = "Set an end time when lending your car, and access ends automatically")
    val endTime by text(zh = "到期时间", en = "End time")
    val removeAccess by text(zh = "移除授权", en = "Remove access")
    val sendInvitation by text(zh = "发送邀请", en = "Send invitation")
    val tryLater by text(zh = "请稍后重试", en = "please try again later")
}
