package com.carai.app.domain.message

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.notify.NotifyChannel
import kotlinx.serialization.Serializable

/** 消息大类：消息中心的 Tab、通知设置的分组 */
enum class MessageCategory(val id: String, private val text: LocalText) {
    VEHICLE("vehicle", text(zh = "车辆", en = "Vehicle")),
    INTERACTION("interaction", text(zh = "互动", en = "Social")),
    SERVICE("service", text(zh = "服务", en = "Service")),
    ACTIVITY("activity", text(zh = "系统与活动", en = "System & offers"));

    val title: String get() = text.value


    val types: List<MessageType> get() = MessageType.entries.filter { it.category == this }
}

/**
 * 消息类型：用户能单独设置接收方式的最小单位。新增一种消息在这里加一项，消息中心、通知设置、助手自动支持。
 *
 * @param id 接口与推送里的 `type`
 * @param keywords 助手听到这些词时认为在说它
 * @param locked 涉及人身和财产安全，不允许关闭，免打扰时段也照常提醒
 */
enum class MessageType(
    val id: String, internal val text: LocalText, val category: MessageCategory, private val hintText: LocalText,
    val keywords: List<String>, val locked: Boolean = false,
) {
    VEHICLE_ALERT("vehicle_alert", text(zh = "安全告警", en = "Security alerts"), MessageCategory.VEHICLE, text(zh = "碰撞、异常移动、胎压过低", en = "Collision, unusual movement, low tire pressure"), listOf("告警", "安全", "报警"), locked = true),
    VEHICLE_REMINDER("vehicle_reminder", text(zh = "用车提醒", en = "Vehicle reminders"), MessageCategory.VEHICLE, text(zh = "充电完成、车门未锁、控车结果", en = "Charging finished, doors unlocked, control results"), listOf("充电", "车辆", "用车")),
    LIKE("like", text(zh = "赞和收藏", en = "Likes and saves"), MessageCategory.INTERACTION, text(zh = "有人赞或收藏了你的内容", en = "Someone liked or saved your content"), listOf("点赞", "赞", "收藏")),
    COMMENT("comment", text(zh = "评论和 @", en = "Comments and mentions"), MessageCategory.INTERACTION, text(zh = "有人评论、回复或 @ 你", en = "Someone commented, replied or mentioned you"), listOf("评论", "回复", "@")),
    FOLLOW("follow", text(zh = "新增关注", en = "New followers"), MessageCategory.INTERACTION, text(zh = "有人关注了你", en = "Someone followed you"), listOf("关注", "粉丝")),
    BOOKING("booking", text(zh = "预约与维保", en = "Bookings and maintenance"), MessageCategory.SERVICE, text(zh = "预约进度、保养到期", en = "Booking progress, maintenance due"), listOf("预约", "保养", "维保", "服务")),
    ORDER("order", text(zh = "订单与反馈", en = "Orders and feedback"), MessageCategory.SERVICE, text(zh = "订单状态、意见反馈的回复", en = "Order status, replies to feedback"), listOf("订单", "反馈")),
    SYSTEM("system", text(zh = "系统通知", en = "System"), MessageCategory.ACTIVITY, text(zh = "账号安全、版本升级", en = "Account security, updates"), listOf("系统")),
    MARKETING("marketing", text(zh = "活动推荐", en = "Offers"), MessageCategory.ACTIVITY, text(zh = "优惠、活动、新品", en = "Deals, events, new products"), listOf("活动", "营销", "广告", "优惠", "促销", "推广"));

    val title: String get() = text.value
    val hint: String get() = hintText.value


    val channel: NotifyChannel
        get() = when (category) {
            MessageCategory.VEHICLE -> NotifyChannel.VEHICLE
            MessageCategory.ACTIVITY -> if (this == MARKETING) NotifyChannel.MARKETING else NotifyChannel.SERVICE
            else -> NotifyChannel.SERVICE
        }

    companion object {
        /** 服务端新增了这个版本不认识的类型时按系统通知处理 */
        fun of(id: String?): MessageType = entries.firstOrNull { it.id == id } ?: SYSTEM

        /** 口语 → 类型。「互动消息」这种大类返回多个；认不出返回空 */
        fun match(text: String): List<MessageType> {
            when {
                "互动" in text || "社区" in text -> return MessageCategory.INTERACTION.types
                "车辆" in text -> return MessageCategory.VEHICLE.types
                "推送" == text.trim() || "消息" == text.trim() -> return emptyList()
            }
            return entries.filter { t -> t.keywords.any { it in text } }
        }
    }
}

@Serializable
data class MessageSender(val id: String, val name: String, val avatar: String = "")

/** @param link 点击后打开的链接，`carai://` 或 https；按外部链接处理 */
@Serializable
data class AppMessage(
    val id: String,
    val type: String,
    val title: String,
    val content: String,
    val sender: MessageSender? = null,
    val link: String = "",
    val createdAtMillis: Long = 0,
    val read: Boolean = false,
) {
    val kind: MessageType get() = MessageType.of(type)
}
