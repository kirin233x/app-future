package com.carai.app.core.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** 美化输出（调试面板 / 日志） */
val PrettyJson: Json = Json(AppJson) { prettyPrint = true }

/** 安全解析：失败返回 null */
fun parseJsonOrNull(text: String): JsonElement? = runCatching { AppJson.parseToJsonElement(text) }.getOrNull()

/**
 * 路径取值：`a.b[0].c`；任何一级不存在返回 null。
 * ```
 * json.path("data.list[0].name")?.asString()
 * ```
 */
fun JsonElement.path(path: String): JsonElement? {
    var cur: JsonElement? = this
    for (seg in path.split('.').filter { it.isNotEmpty() }) {
        val name = seg.substringBefore('[')
        if (name.isNotEmpty()) cur = (cur as? JsonObject)?.get(name)
        var idxPart = seg.substringAfter('[', "")
        while (idxPart.isNotEmpty()) {
            val idx = idxPart.substringBefore(']').toIntOrNull() ?: return null
            cur = (cur as? JsonArray)?.getOrNull(idx)
            idxPart = idxPart.substringAfter('[', "")
        }
        if (cur == null) return null
    }
    return cur
}

fun JsonElement?.asString(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonElement?.asLong(): Long? = (this as? JsonPrimitive)?.longOrNull
fun JsonElement?.asInt(): Int? = asLong()?.toInt()
fun JsonElement?.asDouble(): Double? = (this as? JsonPrimitive)?.doubleOrNull
fun JsonElement?.asBoolean(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

/** Kotlin 值 → JsonElement：支持 null / String / Number / Boolean / Map / List / JsonElement，其它类型用 toString() */
fun Any?.toJsonElement(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (k, v) -> k.toString() to v.toJsonElement() })
    is Iterable<*> -> JsonArray(map { it.toJsonElement() })
    is Array<*> -> JsonArray(map { it.toJsonElement() })
    else -> JsonPrimitive(toString())
}

/** JsonElement → Kotlin 值（Map / List / String / Long / Double / Boolean / null） */
fun JsonElement.toKotlin(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> mapValues { it.value.toKotlin() }
    is JsonArray -> map { it.toKotlin() }
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
}
