package com.carai.app.ui.message

import com.carai.app.core.i18n.text

internal object MessageTexts {
    val preferenceSaved by text(zh = "已设置，可在通知设置里修改", en = "Done. You can change this in notification settings.")
    val undo by text(zh = "撤销", en = "Undo")
    val undoFailed by text(zh = "设置又改过了，请到通知设置里调整", en = "Settings have changed since. Please adjust them in notification settings.")
    fun deliverQuietly(type: String) = text(zh = "「$type」只进消息中心", en = "Deliver “$type” quietly").value
    val deliverQuietlyHint by text(zh = "不推送，也没有红点", en = "No push and no badge")
    fun stopReceiving(type: String) = text(zh = "不再接收「$type」", en = "Stop receiving “$type”").value
    fun block(name: String) = text(zh = "屏蔽 $name", en = "Block $name").value
    val notificationSettings by text(zh = "通知设置", en = "Notification settings")
    val markAllAsRead by text(zh = "全部已读", en = "Mark all as read")
    val noUnreadMessages by text(zh = "没有未读消息", en = "No unread messages")
    val noMessages by text(zh = "暂时没有消息", en = "No messages")
    val systemNotificationsOff by text(zh = "系统通知已关闭，收不到任何推送。点这里打开", en = "System notifications are off, so no push will arrive. Tap to turn them on.")
    val securityAlwaysOn by text(zh = "车辆安全告警不受这里的设置影响，始终会提醒你。", en = "Vehicle security alerts are not affected by these settings.")
    val pushNotifications by text(zh = "接收推送通知", en = "Push notifications")
    val pushHint by text(zh = "关闭后消息仍会进消息中心", en = "When off, messages still appear in Messages")
    val muteForNow by text(zh = "临时静音", en = "Mute for now")
    fun until(time: String) = text(zh = "到$time", en = "Until $time").value
    val oneHour by text(zh = "1 小时", en = "1 hour")
    val threeHours by text(zh = "3 小时", en = "3 hours")
    val eightHours by text(zh = "8 小时", en = "8 hours")
    val untilMorning by text(zh = "到早上 7:00", en = "Until 7:00 AM")
    val resumeNow by text(zh = "立即恢复", en = "Resume now")
    val muteHint by text(zh = "这段时间不推送", en = "No push during this time")
    val showMessageContent by text(zh = "显示消息内容", en = "Show message content")
    val showContentHint by text(zh = "关闭后只显示「你有一条新消息」", en = "When off, only “You have a new message” is shown")
    val doNotDisturb by text(zh = "免打扰", en = "Do not disturb")
    val scheduledDoNotDisturb by text(zh = "定时免打扰", en = "Scheduled do not disturb")
    val quietHoursHint by text(zh = "这段时间只进消息中心，不响铃", en = "Messages arrive silently during this time")
    val repeat by text(zh = "重复", en = "Repeat")
    val overnightHint by text(zh = "跨过零点时按开始那天算", en = "Overnight periods count as the day they start")
    val whichDays by text(zh = "在哪些天免打扰", en = "Which days")
    val blockedUsers by text(zh = "屏蔽的用户", en = "Blocked users")
    val blockHint by text(zh = "在消息中心左滑消息，或在帖子、评论的「更多」里可以屏蔽用户。", en = "Swipe left on a message, or use More on a post or comment, to block someone.")
    val blockedHint by text(zh = "他们的消息、帖子和评论都不会显示。", en = "Their messages, posts and comments are hidden.")
    val noneBlocked by text(zh = "没有屏蔽任何人", en = "No one is blocked")
    val unblock by text(zh = "解除", en = "Unblock")
    val loginToSync by text(zh = "登录后，这些设置会跟随你的账号。", en = "Sign in to keep these settings with your account.")
    val syncedToAccount by text(zh = "设置已保存到账号，换手机后仍然有效。", en = "Saved to your account and kept when you change phones.")
    val systemNotificationPermission by text(zh = "系统通知权限", en = "System notification permission")
    val sameStartAndEnd by text(zh = "开始和结束时间不能相同", en = "Start and end times can't be the same")
    val alwaysOn by text(zh = "始终提醒", en = "Always on")
    val pushIsOff by text(zh = "推送已关闭", en = "Push is off")
    val notifyHint by text(zh = "弹出通知，并显示未读红点", en = "Show a notification and an unread badge")
    val silentHint by text(zh = "不打扰，想看的时候再看", en = "No interruptions. Read them when you like.")
    val alsoHiddenFromMessages by text(zh = "消息中心里也不出现", en = "Also hidden from Messages")
}
