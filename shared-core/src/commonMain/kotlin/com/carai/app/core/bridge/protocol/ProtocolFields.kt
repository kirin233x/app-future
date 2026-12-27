package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.primitiveContent
import com.carai.app.core.bridge.primitiveValue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** 原生返回 `{ok:false, code, message}`，或者返回的内容不符合协议（[PROTOCOL_ERROR]） */
internal class NativeException(val code: String, message: String) : Exception(message)

/** 原生返回的字段缺了或类型不对：说明某一端没有按协议实现 */
internal const val PROTOCOL_ERROR = "protocol"

// 协议里的可选字段带默认值：旧版本的原生没有它也能用。必填字段没有默认值，不能悄悄当成 0
internal fun NativeResult.doubleField(name: String, default: Double? = null): Double = field(name, default) { it.primitiveValue()?.toDoubleOrNull()?.takeIf { v -> v.isFinite() } }
internal fun NativeResult.longField(name: String, default: Long? = null): Long = field(name, default) { it.primitiveValue()?.toDoubleOrNull()?.takeIf { v -> v.isFinite() }?.toLong() }
internal fun NativeResult.intField(name: String, default: Int? = null): Int = longField(name, default?.toLong()).toInt()
internal fun NativeResult.boolField(name: String, default: Boolean? = null): Boolean = field(name, default) { when (it.primitiveContent()) { "true", "1" -> true; "false", "0" -> false; else -> null } }
internal fun NativeResult.stringField(name: String, default: String? = null): String = field(name, default) { v -> v.primitiveContent().takeIf { v.primitiveValue() == null } }
internal fun NativeResult.arrayField(name: String): JsonArray = field(name, null) { it as? JsonArray }
internal fun NativeResult.objectField(name: String): JsonObject = field(name, null) { it as? JsonObject }

/** 对象数组，每一项都要符合协议 */
internal fun <T> NativeResult.listField(name: String, item: (NativeResult) -> T): List<T> =
    arrayField(name).map { item(NativeResult(it as? JsonObject ?: throw NativeException(PROTOCOL_ERROR, "字段 $name 里有不是对象的内容"))) }

/** 没有这个字段时是 null，有但类型不对仍然算错 */
internal fun <T> NativeResult.optional(name: String, read: NativeResult.(String) -> T): T? = if (get(name) == null || get(name) == JsonNull) null else read(name)

private fun <T : Any> NativeResult.field(name: String, default: T?, parse: (JsonElement) -> T?): T {
    val value = get(name)?.takeIf { it != JsonNull } ?: return default ?: throw NativeException(PROTOCOL_ERROR, "缺少字段 $name")
    return parse(value) ?: throw NativeException(PROTOCOL_ERROR, "字段 $name 的类型不对")
}
