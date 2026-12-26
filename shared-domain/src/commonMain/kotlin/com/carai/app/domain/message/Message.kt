package com.carai.app.domain.message

import com.carai.app.core.i18n.i18n
import com.carai.app.core.notify.NotifyChannel
import kotlinx.serialization.Serializable

/** 消息大类：消息中心的 Tab、通知设置的分组 */
enum class MessageCategory(val id: String, private val textId: String) {
    VEHICLE("vehicle", textId = "message_category_vehicle"),
    INTERACTION("interaction", textId = "message_category_interaction"),
    SERVICE("service", textId = "message_category_service"),
    ACTIVITY("activity", textId = "message_category_activity");

    val title: String get() = i18n(textId)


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
    val id: String, internal val textId: String, val category: MessageCategory, private val hintTextId: String,
    val keywords: List<String>, val locked: Boolean = false,
) {
    VEHICLE_ALERT("vehicle_alert", textId = "message_type_vehicle_alert", MessageCategory.VEHICLE, hintTextId = "message_type_vehicle_alert_hint", listOf("告警", "安全", "报警"), locked = true),
    VEHICLE_REMINDER("vehicle_reminder", textId = "message_type_vehicle_reminder", MessageCategory.VEHICLE, hintTextId = "message_type_vehicle_reminder_hint", listOf("充电", "车辆", "用车")),
    LIKE("like", textId = "message_type_like", MessageCategory.INTERACTION, hintTextId = "message_type_like_hint", listOf("点赞", "赞", "收藏")),
    COMMENT("comment", textId = "message_type_comment", MessageCategory.INTERACTION, hintTextId = "message_type_comment_hint", listOf("评论", "回复", "@")),
    FOLLOW("follow", textId = "message_type_follow", MessageCategory.INTERACTION, hintTextId = "message_type_follow_hint", listOf("关注", "粉丝")),
    BOOKING("booking", textId = "message_type_booking", MessageCategory.SERVICE, hintTextId = "message_type_booking_hint", listOf("预约", "保养", "维保", "服务")),
    ORDER("order", textId = "message_type_order", MessageCategory.SERVICE, hintTextId = "message_type_order_hint", listOf("订单", "反馈")),
    SYSTEM("system", textId = "message_type_system", MessageCategory.ACTIVITY, hintTextId = "message_type_system_hint", listOf("系统")),
    MARKETING("marketing", textId = "message_type_marketing", MessageCategory.ACTIVITY, hintTextId = "message_type_marketing_hint", listOf("活动", "营销", "广告", "优惠", "促销", "推广"));

    val title: String get() = i18n(textId)
    val hint: String get() = i18n(hintTextId)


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
