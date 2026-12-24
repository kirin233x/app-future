package com.carai.app.domain.message

import com.carai.app.core.notify.NotifyChannel
import kotlinx.serialization.Serializable

/** 消息大类：消息中心的 Tab、通知设置的分组 */
enum class MessageCategory(val id: String, val title: String) {
    VEHICLE("vehicle", "车辆"),
    INTERACTION("interaction", "互动"),
    SERVICE("service", "服务"),
    ACTIVITY("activity", "系统与活动");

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
    val id: String, val title: String, val category: MessageCategory, val hint: String,
    val keywords: List<String>, val locked: Boolean = false,
) {
    VEHICLE_ALERT("vehicle_alert", "安全告警", MessageCategory.VEHICLE, "碰撞、异常移动、胎压过低", listOf("告警", "安全", "报警"), locked = true),
    VEHICLE_REMINDER("vehicle_reminder", "用车提醒", MessageCategory.VEHICLE, "充电完成、车门未锁、控车结果", listOf("充电", "车辆", "用车")),
    LIKE("like", "赞和收藏", MessageCategory.INTERACTION, "有人赞或收藏了你的内容", listOf("点赞", "赞", "收藏")),
    COMMENT("comment", "评论和 @", MessageCategory.INTERACTION, "有人评论、回复或 @ 你", listOf("评论", "回复", "@")),
    FOLLOW("follow", "新增关注", MessageCategory.INTERACTION, "有人关注了你", listOf("关注", "粉丝")),
    BOOKING("booking", "预约与维保", MessageCategory.SERVICE, "预约进度、保养到期", listOf("预约", "保养", "维保", "服务")),
    ORDER("order", "订单与反馈", MessageCategory.SERVICE, "订单状态、意见反馈的回复", listOf("订单", "反馈")),
    SYSTEM("system", "系统通知", MessageCategory.ACTIVITY, "账号安全、版本升级", listOf("系统")),
    MARKETING("marketing", "活动推荐", MessageCategory.ACTIVITY, "优惠、活动、新品", listOf("活动", "营销", "广告", "优惠", "促销", "推广"));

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
