package com.carai.app.core.json

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer

/**
 * 全工程统一的 Json 配置。接口模型一律用 @Serializable data class + AppJson，不要各处 new Json { }。
 * - ignoreUnknownKeys：服务端加字段不崩
 * - coerceInputValues：null / 非法枚举回落到默认值
 * - explicitNulls=false：null 字段不输出，减小请求体
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
    encodeDefaults = true
}

/** 解析失败返回 null，不抛异常 */
inline fun <reified T> Json.decodeOrNull(text: String): T? =
    try {
        decodeFromString(serializer<T>(), text)
    } catch (_: Throwable) {
        null
    }

fun <T> Json.decodeOrNull(serializer: KSerializer<T>, text: String): T? =
    try {
        decodeFromString(serializer, text)
    } catch (_: Throwable) {
        null
    }

/** 把任意 @Serializable 对象转成 JsonElement（用作 HTTP 请求体：http.post<Resp>("/x", jsonBody(req))） */
inline fun <reified T> jsonBody(value: T, json: Json = AppJson): JsonElement = json.encodeToJsonElement(serializer<T>(), value)
