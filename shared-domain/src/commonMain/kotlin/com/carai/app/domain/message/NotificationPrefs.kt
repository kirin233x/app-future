package com.carai.app.domain.message

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 一类消息怎么收 */
@Serializable
enum class ReceiveMode(private val text: LocalText) {
    /** 推送提醒，消息中心有红点 */
    @SerialName("notify") NOTIFY(text(zh = "推送提醒", en = "Notify")),
    /** 只进消息中心，不推送、没有红点 */
    @SerialName("silent") SILENT(text(zh = "只进消息中心", en = "Deliver quietly")),
    /** 完全不收 */
    @SerialName("block") BLOCK(text(zh = "不接收", en = "Don't receive"));

    val title: String get() = text.value
}

/** 免打扰时段在哪些天生效；不考虑法定节假日 */
@Serializable
enum class QuietDays(internal val text: LocalText, private val days: IntRange) {
    @SerialName("every_day") EVERY_DAY(text(zh = "每天", en = "Every day"), 1..7),
    @SerialName("workdays") WORKDAYS(text(zh = "周一到周五", en = "Mon to Fri"), 1..5),
    @SerialName("weekend") WEEKEND(text(zh = "周六和周日", en = "Sat and Sun"), 6..7);

    val title: String get() = text.value


    /** [dayOfWeek] 周一 = 1，周日 = 7 */
    operator fun contains(dayOfWeek: Int) = dayOfWeek in days
}

/** 免打扰时段，按一天中的分钟数；开始晚于结束表示跨夜，跨夜时按开始那天算：周五 22:00 到周六 07:00 属于周五 */
@Serializable
data class QuietHours(
    val enabled: Boolean = false, val startMinute: Int = 22 * 60, val endMinute: Int = 7 * 60, val days: QuietDays = QuietDays.EVERY_DAY,
) {
    val overnight: Boolean get() = startMinute > endMinute

    /** [dayOfWeek] 周一 = 1，周日 = 7 */
    fun contains(minuteOfDay: Int, dayOfWeek: Int): Boolean = when {
        !enabled || startMinute == endMinute -> false
        !overnight -> minuteOfDay in startMinute until endMinute && dayOfWeek in days
        minuteOfDay >= startMinute -> dayOfWeek in days
        else -> minuteOfDay < endMinute && (if (dayOfWeek == 1) 7 else dayOfWeek - 1) in days
    }
}

/**
 * 通知偏好，按账号保存。服务端推送前按它过滤；App 内收到的实时消息用 [decide] 判断，规则相同。
 *
 * @param modes 只存用户改过的类型，没有的用默认值；以后调整默认值时不影响用户的选择
 * @param mutedUntil 临时静音到这个时刻（毫秒），过后自动恢复
 */
@Serializable
data class NotificationPrefs(
    val enabled: Boolean = true,
    val modes: Map<String, ReceiveMode> = emptyMap(),
    val quietHours: QuietHours = QuietHours(),
    val mutedUntil: Long = 0,
    val blockedSenders: List<MessageSender> = emptyList(),
    /** 关闭后锁屏和横幅只显示「你有一条新消息」 */
    val showPreview: Boolean = true,
) {
    fun modeOf(type: MessageType): ReceiveMode = when {
        type.locked -> ReceiveMode.NOTIFY
        else -> modes[type.id] ?: if (type == MessageType.MARKETING) ReceiveMode.SILENT else ReceiveMode.NOTIFY
    }

    fun withMode(types: Collection<MessageType>, mode: ReceiveMode) =
        copy(modes = modes + types.filterNot { it.locked }.associate { it.id to mode })

    fun isBlocked(senderId: String?): Boolean = senderId != null && blockedSenders.any { it.id == senderId }

    /** 是否出现在消息中心 */
    fun accepts(message: AppMessage): Boolean = !isBlocked(message.sender?.id) && modeOf(message.kind) != ReceiveMode.BLOCK

    /** 是否弹通知；安全告警不受总开关、免打扰影响 */
    fun decide(message: AppMessage, nowMillis: Long, minuteOfDay: Int, dayOfWeek: Int): Delivery = explain(message, nowMillis, minuteOfDay, dayOfWeek).delivery

    /** 排在前面的原因优先 */
    fun explain(message: AppMessage, nowMillis: Long, minuteOfDay: Int, dayOfWeek: Int): DeliveryReason = when {
        message.kind.locked -> DeliveryReason.LOCKED
        isBlocked(message.sender?.id) -> DeliveryReason.SENDER_BLOCKED
        modeOf(message.kind) == ReceiveMode.BLOCK -> DeliveryReason.TYPE_BLOCKED
        !enabled -> DeliveryReason.PUSH_OFF
        modeOf(message.kind) == ReceiveMode.SILENT -> DeliveryReason.TYPE_SILENT
        nowMillis < mutedUntil -> DeliveryReason.MUTED
        quietHours.contains(minuteOfDay, dayOfWeek) -> DeliveryReason.QUIET_HOURS
        else -> DeliveryReason.ALLOWED
    }
}

/** 一条消息为什么这样处理 */
enum class DeliveryReason(val delivery: Delivery, private val reasonText: LocalText) {
    LOCKED(Delivery.ALERT, text(zh = "安全类消息，始终提醒", en = "Security message, always notifies")),
    SENDER_BLOCKED(Delivery.DROP, text(zh = "屏蔽了这个发送者", en = "Sender is blocked")),
    TYPE_BLOCKED(Delivery.DROP, text(zh = "这类消息设为不接收", en = "This type is turned off")),
    PUSH_OFF(Delivery.QUIET, text(zh = "推送总开关关着", en = "Push is off")),
    TYPE_SILENT(Delivery.QUIET, text(zh = "这类消息设为只进消息中心", en = "This type is delivered quietly")),
    MUTED(Delivery.QUIET, text(zh = "正在临时静音", en = "Muted for now")),
    QUIET_HOURS(Delivery.QUIET, text(zh = "在免打扰时段内", en = "Do not disturb is active")),
    ALLOWED(Delivery.ALERT, text(zh = "设置允许提醒", en = "Allowed by settings"));

    val text: String get() = reasonText.value
}

enum class Delivery {
    /** 弹通知 */
    ALERT,
    /** 只进消息中心 */
    QUIET,
    /** 丢弃 */
    DROP,
}
