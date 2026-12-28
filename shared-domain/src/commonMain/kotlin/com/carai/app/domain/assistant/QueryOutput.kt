package com.carai.app.domain.assistant

import com.carai.app.domain.genui.binding.Binder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject

enum class FieldType(val title: String) { NUMBER("数字"), TEXT("文字"), FLAG("是或否") }

/**
 * 查询结果里的一个字段。
 * @param path 在 [AssistantReply.data] 里的位置；数组写 `days[].distance_km`
 * @param unit 数字的单位。单位不同的两个数不能相减，见 `Calculator`
 */
class DataField(val path: String, val title: String, val type: FieldType, val unit: String = "")

fun number(path: String, title: String, unit: String = "") = DataField(path, title, FieldType.NUMBER, unit)
fun text(path: String, title: String) = DataField(path, title, FieldType.TEXT)
fun flag(path: String, title: String) = DataField(path, title, FieldType.FLAG)

/**
 * 一个查询能给出什么数据。大模型按它引用和组合，所以要写真实情况：
 * @param covers 数据的时间范围和口径，如「近 7 天，含今天」
 * @param source 数据从哪里来
 * @param validMinutes 过多久就不能当作现在的情况；null 表示历史数据，不会变
 * @param access 除了登录、绑车以外还要什么权限
 * @param fields **只有写在这里的字段才会交给大模型**，车架号、位置、手机号这类不要写
 */
class QueryOutput(val covers: String, val source: String, val validMinutes: Int?, vararg val fields: DataField, val access: String = "") {
    private val types = fields.associate { it.path to it.type }

    /** 给大模型的说明，接在功能描述后面 */
    fun describe(): String = "。数据：$covers" + (if (validMinutes != null) "，$validMinutes 分钟内有效" else "") + "。字段：" +
        fields.joinToString("；") { "${it.path} ${it.title}${if (it.unit.isEmpty()) "" else "（${it.unit}）"}" }

    /** 只留登记过、类型对得上的字段。没有的就是没有，不补 0 */
    fun only(data: JsonObject): JsonObject = pick(data, "") as? JsonObject ?: JsonObject(emptyMap())

    private fun pick(e: JsonElement, path: String): JsonElement? = when (e) {
        is JsonNull -> null
        is JsonObject -> JsonObject(e.mapNotNull { (k, v) -> pick(v, if (path.isEmpty()) k else "$path.$k")?.let { k to it } }.toMap()).takeIf { it.isNotEmpty() || path.isEmpty() }
        is JsonArray -> JsonArray(e.mapNotNull { pick(it, "$path[]") }).takeIf { a -> a.isNotEmpty() || types.keys.any { it.startsWith("$path[]") } }
        is JsonPrimitive -> e.takeIf {
            when (types[path]) {
                FieldType.NUMBER -> !e.isString && Binder.asNumber(e) != null
                FieldType.TEXT -> e.isString
                FieldType.FLAG -> e.booleanOrNull != null
                null -> false
            }
        }
    }

    companion object {
        const val AS_OF = "as_of"
        const val TEXT = "text"

        /** 查询结果交给大模型的样子：登记过的字段，加上一句话的回答和查询时间。没有登记 [output] 的只有后两样 */
        fun give(output: QueryOutput?, reply: AssistantReply, asOf: String): JsonObject = buildJsonObject {
            reply.data?.let { output?.only(it) }?.forEach { (k, v) -> put(k, v) }
            put(TEXT, JsonPrimitive(reply.text))
            put(AS_OF, JsonPrimitive(asOf))
        }
    }
}
