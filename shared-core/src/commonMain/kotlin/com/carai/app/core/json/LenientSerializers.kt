package com.carai.app.core.json

import com.carai.app.core.time.DateTimes
import kotlinx.datetime.Instant
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.reflect.KClass

/*
 * 容错序列化器：服务端类型不稳定时按字段启用，不做成全局行为（全局放宽会把真正的协议错误藏起来）。
 * ```
 * @Serializable
 * data class Order(
 *     val id: LenientString = "",            // 1001 或 "1001"
 *     val count: LenientInt = 0,             // 3、"3"、3.0、null
 *     val paid: LenientBoolean = false,      // true、"true"、1、"1"
 *     val createdAt: ServerTime? = null,     // 毫秒、秒、"2026-12-10 08:30:00"、ISO-8601
 *     @Serializable(with = LenientListSerializer::class) val tags: List<String> = emptyList(), // null、""、坏元素
 *     @Serializable(with = OrderState.Safe::class) val state: OrderState = OrderState.UNKNOWN,
 * )
 * ```
 * 字段缺失仍靠默认值，所以这些字段都要写默认值。
 */

typealias LenientString = @Serializable(with = LenientStringSerializer::class) String
typealias LenientInt = @Serializable(with = LenientIntSerializer::class) Int
typealias LenientLong = @Serializable(with = LenientLongSerializer::class) Long
typealias LenientDouble = @Serializable(with = LenientDoubleSerializer::class) Double
typealias LenientBoolean = @Serializable(with = LenientBooleanSerializer::class) Boolean
typealias ServerTime = @Serializable(with = ServerTimeSerializer::class) Instant

/** 标量的原文；对象 / 数组 / null 返回 null */
private fun Decoder.scalar(): String? {
    val json = this as? JsonDecoder ?: return decodeString()
    return (json.decodeJsonElement() as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()
}

abstract class LenientScalarSerializer<T>(name: String, kind: PrimitiveKind, private val default: T) : KSerializer<T> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("carai.$name", kind)
    protected abstract fun parse(text: String): T?
    override fun deserialize(decoder: Decoder): T = decoder.scalar()?.let(::parse) ?: default
}

object LenientStringSerializer : LenientScalarSerializer<String>("LenientString", PrimitiveKind.STRING, "") {
    override fun parse(text: String) = text
    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

// 先按整数解析：Long 转 Double 会丢精度（订单号、雪花 ID）
private fun String.lenientLong(): Long? = toLongOrNull() ?: toDoubleOrNull()?.takeIf { !it.isNaN() }?.toLong()

object LenientLongSerializer : LenientScalarSerializer<Long>("LenientLong", PrimitiveKind.LONG, 0L) {
    override fun parse(text: String) = text.lenientLong()
    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}

object LenientIntSerializer : LenientScalarSerializer<Int>("LenientInt", PrimitiveKind.INT, 0) {
    override fun parse(text: String) = text.lenientLong()?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()
    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}

object LenientDoubleSerializer : LenientScalarSerializer<Double>("LenientDouble", PrimitiveKind.DOUBLE, 0.0) {
    override fun parse(text: String) = text.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    override fun serialize(encoder: Encoder, value: Double) = encoder.encodeDouble(value)
}

object LenientBooleanSerializer : LenientScalarSerializer<Boolean>("LenientBoolean", PrimitiveKind.BOOLEAN, false) {
    override fun parse(text: String): Boolean? = when (text.lowercase()) {
        "true", "1", "yes", "y" -> true
        "false", "0", "no", "n" -> false
        else -> null
    }
    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

/**
 * 服务端时间 → Instant：毫秒 / 秒时间戳（数字或字符串）、ISO-8601、`yyyy-MM-dd HH:mm:ss`、`yyyy-MM-dd`（按设备时区）。
 * 认不出的内容抛 SerializationException：时间悄悄变成 1970 年比解析失败更难发现。编码输出毫秒。
 */
object ServerTimeSerializer : KSerializer<Instant> {
    /** 小于它的时间戳当作秒：1e11 毫秒是 1973 年，1e11 秒是 5138 年，不会混淆 */
    private const val SECONDS_LIMIT = 100_000_000_000L

    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("carai.ServerTime", PrimitiveKind.LONG)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeLong(value.toEpochMilliseconds())
    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.scalar().orEmpty()
        return parse(text) ?: throw kotlinx.serialization.SerializationException("无法识别的时间：${text.take(40)}")
    }

    fun parse(text: String): Instant? {
        text.lenientLong()?.let { n -> return Instant.fromEpochMilliseconds(if (n in -SECONDS_LIMIT until SECONDS_LIMIT) n * 1000 else n) }
        return DateTimes.parseIso(text) ?: DateTimes.parse(text) ?: DateTimes.parse(text, DateTimes.DATE_PATTERN)
    }
}

/** 列表容错：null / 非数组 → 空列表；解析不了的元素跳过，不让一条脏数据毁掉整页 */
open class LenientListSerializer<T>(private val element: KSerializer<T>) : KSerializer<List<T>> {
    private val delegate = ListSerializer(element)
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: List<T>) = delegate.serialize(encoder, value)
    override fun deserialize(decoder: Decoder): List<T> {
        val json = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val array = json.decodeJsonElement() as? JsonArray ?: return emptyList()
        return array.mapNotNull { runCatching { json.json.decodeFromJsonElement(element, it) }.getOrNull() }
    }
}

/**
 * 枚举容错：未知取值回落到 [default]。AppJson 的 coerceInputValues 只对「有默认值的字段」生效，
 * 列表元素、Map 值、没有默认值的字段遇到新枚举仍会整体解析失败，这些地方用它。
 * ```
 * enum class OrderState(val code: String) {
 *     PAID("paid"), UNKNOWN("");
 *     object Safe : SafeEnumSerializer<OrderState>("OrderState", entries, UNKNOWN, { it.code })
 * }
 * ```
 * [id] 是接口里的取值（字符串或数字都行，按文本比较，不区分大小写），默认用枚举名。
 */
open class SafeEnumSerializer<T : Enum<T>>(
    name: String,
    private val values: List<T>,
    private val default: T,
    private val id: (T) -> String = { it.name },
) : KSerializer<T> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("carai.SafeEnum.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(id(value))
    override fun deserialize(decoder: Decoder): T {
        val text = decoder.scalar() ?: return default
        return values.firstOrNull { id(it).equals(text, ignoreCase = true) } ?: default
    }
}

/**
 * 按类型字段区分的多态列表（首页楼层、消息流）：未知类型、缺类型字段都落到 [fallback]，老版本 App 遇到新楼层不会崩。
 * ```
 * @Serializable(with = FloorSerializer::class)
 * sealed interface Floor { val type: String }
 * @Serializable data class BannerFloor(override val type: String = "banner", val images: List<String> = emptyList()) : Floor
 * @Serializable data class UnknownFloor(override val type: String = "") : Floor
 * object FloorSerializer : TypedPolymorphicSerializer<Floor>(
 *     Floor::class, UnknownFloor.serializer(), "banner" to BannerFloor.serializer(),
 * )
 * ```
 * 类型字段由模型自己声明（编码时原样写出）。
 */
open class TypedPolymorphicSerializer<T : Any>(
    baseClass: KClass<T>,
    private val fallback: DeserializationStrategy<T>,
    vararg types: Pair<String, DeserializationStrategy<T>>,
    private val typeField: String = "type",
) : JsonContentPolymorphicSerializer<T>(baseClass) {
    private val table = types.toMap()
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<T> =
        table[element.path(typeField).asString()] ?: fallback
}
